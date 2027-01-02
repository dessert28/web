package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhidao.adapter.HospitalAdapter;
import com.zhidao.adapter.HospitalAdapterRegistry;
import com.zhidao.common.BizException;
import com.zhidao.dto.BookingRequest;
import com.zhidao.dto.RescheduleRequest;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Department;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.DoctorSchedule;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DepartmentMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.DoctorScheduleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 预约业务。
 *
 * <p>这个类最值得看的是<b>状态迁移的校验位置</b>：
 * 规则写在 Service 里而不是实体里，因为"能不能从 CREATED 变成 CANCELLED"
 * 是业务判断，不是数据的属性。把状态机塞进实体，等于让每个用到实体的地方
 * 都继承一套它可能不该遵守的规则。
 *
 * <p>另一件事：<b>下单失败不能悄悄吞掉</b>。
 * 院方返回"该时段已满"和"接口超时"是完全不同的两件事 ——
 * 前者让用户换个时间，后者应该重试。所以 {@link HospitalAdapter.BookingResult}
 * 带回了 message，而不是一个 boolean。
 *
 * <p>挂号支持两条兼容链路：不传 {@code doctorId} 时按科室号源挂号（原有行为）；
 * 传 {@code doctorId} 时额外校验医生启用、院区/科室归属与医生排班号源，
 * 并在同一时段锁内原子扣减 {@code doctor_schedule.remaining_slots}。
 * 患者身份（userId）由 Controller 从 JWT 读取后传入，Service 不信任外部 id。
 * 所有订单查询都按 userId 做归属校验，越权访问按 40400“预约单不存在”处理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {

    /** 合法迁移：源状态 -> 允许的目标状态集合 */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            BookingOrder.STATUS_CREATED, Set.of(BookingOrder.STATUS_CONFIRMED, BookingOrder.STATUS_CANCELLED),
            BookingOrder.STATUS_CONFIRMED, Set.of(BookingOrder.STATUS_COMPLETED, BookingOrder.STATUS_CANCELLED),
            BookingOrder.STATUS_COMPLETED, Set.of(),
            BookingOrder.STATUS_CANCELLED, Set.of()
    );

    private final BookingOrderMapper bookingMapper;
    private final HospitalAdapterRegistry adapters;
    private final DoctorMapper doctorMapper;
    private final DepartmentMapper departmentMapper;
    private final DoctorScheduleMapper scheduleMapper;
    private final FamilyMemberService memberService;
    private final TransactionTemplate transactionTemplate;

    /*
     * ============================ 号源并发串行化 ============================
     *
     * 【要解决什么】
     * create() 原本是"先问院方再落库"：两个人同时点同一个时段，
     * 都通过 remaining 检查、都拿到院方单号、都落库 —— 该时段卖出 4 个号，
     * 而容量只有 3。超出容量的那一位是患者到了医院才发现没号的来源。
     *
     * 【方案：应用层按"院区 + 科室 + 时段"分段加锁】
     * 粒度取这三者的组合，而不是一把全局锁：
     *   · 全局锁实现两行，但会把整个挂号入口串成单通道 ——
     *     一个皮肤科患者下单，阻塞一条街外的心内科患者，旺季直接排队超时
     *   · 按记录加锁（user / order）粒度太细，挡不住"不同人抢同一个号"
     * 同一时段的冲突才是真正需要互斥的，容量是按时段算的，
     * 锁的粒度就该等于容量的粒度。
     *
     * 【为什么是进程内锁而不是分布式锁】
     * 当前部署形态是单实例（docs/10 D6：不引 Redis）。ReentrantLock 在
     * 单实例里就是完备的。**但要诚实说明它的边界**：多实例部署时
     * 各 JVM 各有一张锁表，彼此看不见，这一层保护会失效 ——
     * 那时必须换 Redis / 数据库行锁（docs/08 §5 已列为国赛项）。
     * 这也正是下面"锁内重查号源"依然必要的原因：它让正确性不完全依赖锁。
     */
    private final ConcurrentHashMap<String, ReentrantLock> slotLocks = new ConcurrentHashMap<>();

    /**
     * 等锁的上限，单位毫秒。
     *
     * <p>3 秒的来历：一次下单要串行经过"查号源 + 调院方 book + 落库"，
     * Mock 下是毫秒级，真实院方接口按 1 秒量级预留。3 秒足够让
     * 同时点击的第二、第三个人依次通过（每人只占几百毫秒），
     * 又不至于让用户在界面上干等。
     *
     * <p>超过这个值说明该时段确实被挤爆了，此时**快速失败并告知重试**
     * 比无限等待好：让用户盯着转圈 30 秒最后超时，比直接说
     * "稍后重试"糟糕得多。
     */
    private static final long LOCK_WAIT_MILLIS = 3000L;

    /**
     * 锁 key 的构造。
     *
     * <p><b>为什么是这三段拼起来</b>：容量的定义本来就是
     * "某院区某科室某时段放几个号"（见 {@link HospitalAdapter.Slot#remaining}），
     * 锁的粒度必须与容量的粒度一致 —— 宽了会误伤其他时段的正常下单，
     * 窄了（比如漏掉院区）会让两家院区同一钟点被互相阻塞。
     *
     * <p><b>为什么用 \u0000 分隔而不是 "-" 或 "|"</b>：
     * 院区编码、科室名都是外部输入，科室名本身还可能含 "-"（"口腔-正畸"）。
     * 用可打印字符拼接会出现 key 碰撞：("A-B","C") 与 ("A","B-C") 拼出同一个字符串，
     * 于是两个毫不相干的时段争同一把锁 —— 表现为偶发的"线上有人下单，我这边被拒"，
     * 这种 bug 靠复现几乎查不出来。
     * \u0000（NUL）不可能出现在合法的 HTTP 参数里，用它做分隔符能保证拼接无歧义。
     */
    private String lockKey(String hospitalCode, String department, LocalDateTime visitTime) {
        return hospitalCode + '\u0000' + department + '\u0000' + visitTime;
    }

    /**
     * 查询号源，并扣减**已被本地预约占用**的数量。
     *
     * <p>为什么要在这里扣：适配器（{@link HospitalAdapter}）代表的是**院方**，
     * 它能说的只是"我们放出了几个号"。而我们本地已经下过的单，
     * 院方适配器并不知道 —— Mock 实现甚至把 remaining 写死成 1。
     *
     * <p>实测缺陷（2026-11-15）：同一时段下单成功后，
     * 再查号源仍然显示 remaining=1，看起来"无限可约"。
     * 虽然重复下单会被 409 拦住，但**展示给用户的数字是错的** ——
     * 患者会以为还有号，点进去才发现被拒。这比没有号更让人困惑。
     *
     * <p>扣减逻辑放在 Service 而不是适配器：
     * 适配器是对院方协议的抽象，不该知道我们的订单表。
     * 一旦把订单查询塞进适配器，换真实院方对接时就要重写一遍。
     *
     * <p>只统计**未取消**的单：CANCELLED 之后号应该回到池子里。
     *
     * <p>公开接口（Controller 的 GET /api/bookings/slots 允许匿名调用），
     * 只读不改库；未接入院区由 {@code adapters.of} 抛 40000。
     *
     * @param hospitalCode 院区编码
     * @param department   科室名称
     * @param date         就诊日期
     * @return 过滤掉已过去时段并扣除本地占用后的号源列表
     */
    public List<HospitalAdapter.Slot> querySlots(String hospitalCode, String department, LocalDate date) {
        HospitalAdapter adapter = adapters.of(hospitalCode);
        LocalDateTime now = LocalDateTime.now();
        List<HospitalAdapter.Slot> raw = adapter.querySlots(department, date).stream()
                .filter(slot -> slot.visitTime().isAfter(now))
                .toList();
        if (raw.isEmpty() || adapter.reportsLiveAvailability()) {
            return raw;
        }

        /*
         * 一次查出这一天该科室所有未取消的订单，在内存里按时间做减。
         * 不逐条 SQL 查：号源通常十几个，逐条查是 N+1。
         */
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        List<BookingOrder> booked = bookingMapper.selectList(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getHospitalCode, hospitalCode)
                .eq(BookingOrder::getDepartment, department)
                .ge(BookingOrder::getVisitTime, dayStart)
                .lt(BookingOrder::getVisitTime, dayEnd)
                .ne(BookingOrder::getStatus, "CANCELLED"));

        Map<LocalDateTime, Long> bookedByTime = booked.stream()
                .collect(Collectors.groupingBy(BookingOrder::getVisitTime, Collectors.counting()));

        return raw.stream()
                .map(s -> new HospitalAdapter.Slot(
                        s.visitTime(),
                        s.doctorName(),
                        // 不出现负数：号可能被其他渠道占掉，remaining 最低显示 0
                        Math.max(0, s.remaining() - bookedByTime.getOrDefault(s.visitTime(), 0L).intValue())))
                .toList();
    }

    /**
     * 查询当前用户的预约单列表。
     *
     * <p>按 visitTime 倒序（最近就诊在前）；只返回属于 userId 的未删除订单。
     * userId 必须来自登录令牌，不能由请求参数指定。
     *
     * @param userId 当前登录用户 id
     * @return 该用户的预约单列表
     */
    public List<BookingOrder> list(long userId) {
        Long memberId = memberService.resolveCurrent(userId);
        return bookingMapper.selectList(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, userId)
                .isNull(memberId == null, BookingOrder::getMemberId)
                .eq(memberId != null, BookingOrder::getMemberId, memberId)
                .orderByDesc(BookingOrder::getVisitTime));
    }

    /**
     * 按 id 查询当前用户的预约单。
     *
     * <p>归属校验：订单不存在、已逻辑删除或不属于 userId 时统一抛
     * 40400“预约单不存在”，不区分“不存在”和“无权访问”，避免泄露他人订单 id 是否存在。
     *
     * @param userId 当前登录用户 id
     * @param id     预约单 id
     * @return 预约单
     * @throws BizException 40400 预约单不存在或无权访问
     */
    public BookingOrder get(long userId, long id) {
        return get(userId, id, false);
    }

    private BookingOrder get(long userId, long id, boolean lockOrder) {
        Long memberId = memberService.resolveCurrent(userId);
        BookingOrder o = bookingMapper.selectOne(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getId, id)
                .eq(BookingOrder::getUserId, userId)
                .isNull(memberId == null, BookingOrder::getMemberId)
                .eq(memberId != null, BookingOrder::getMemberId, memberId)
                .last(lockOrder, "FOR UPDATE"));
        if (o == null) {
            throw new BizException(40400, "预约单不存在");
        }
        return o;
    }

    /**
     * 建单。
     *
     * <p>顺序很重要：<b>先问院方能不能约，再落库</b>。
     * 反过来先落库再问，院方失败时数据库里会留下一张永远挂着的单，
     * 而提醒引擎会继续为它排提醒 —— 用户收到"明天空腹抽血"，
     * 但那个号根本没约上。
     *
     * <p><b>并发安全</b>：上面那条顺序单独看是错的 ——
     * "都先问院方、都成功、再都落库"会超出容量。所以真正执行的顺序是：
     * <pre>
     *   抢该时段的锁（tryLock，最多等 3 秒）
     *     → 锁内重新查号源（querySlots 已扣掉本地未取消的单）
     *     → remaining &lt;= 0 直接拒绝
     *     → 调院方 book
     *     → 落库
     *   → finally 释放锁，并清掉 map 里的条目
     * </pre>
     *
     * <p><b>为什么锁内要重查号源</b>：{@link HospitalAdapter.Slot} 只有
     * remaining（剩余），没有总容量，适配器也不知道我们本地已经下过几单。
     * 而 {@link #querySlots} 已经把"本地未取消订单"从院方 remaining 里扣掉了，
     * 所以它给出的就是"此刻真正还能约几个"。锁内重查一次，
     * 第二个进来的人看到的就是"已被前一位减过"的数字 —— 不会盲抢。
     * 这样做的额外好处：正确性不完全押在锁上。即便将来多实例部署、
     * 进程内锁失效，锁内重查 + 院方侧的容量控制仍能拦住绝大部分超卖。
     *
     * <p><b>为什么不改适配器接口</b>：{@link HospitalAdapter} 是对院方协议的抽象，
     * 院方只承诺"给你 remaining"。要求它提供"总容量"或"预占"，
     * 等于给每一家待接入的医院加一条它们多半做不到的义务。
     *
     * <p>事务边界：<b>不能在方法上加 {@code @Transactional}</b>。
     * Spring 代理会把 {@code @Transactional} 拦截器套在整个方法外面，
     * 导致 {@code finally { lock.unlock(); }} 在事务真正提交之前就释放了锁 ——
     * 下一位线程立刻抢到锁并查询数据库，在 READ_COMMITTED 下看不到上一位
     * 尚未提交的订单，从而出现"commit-after-unlock"超卖竞态。
     * 因此这里先获取 {@link ReentrantLock}，再在锁内用编程式
     * {@link TransactionTemplate} 执行号源重查、院方下单与落库，
     * 确保数据库事务完全提交/回滚之后才释放锁并清理锁表。
     *
     * <p>指定医生分支（{@code req.doctorId() != null}）：
     * <ul>
     *   <li>锁前校验医生存在且启用、院区一致、医生所属科室名与请求科室一致，
     *       失败抛 40000；按 visitTime 小时推导 period（&lt;12 为 AM，否则 PM）</li>
     *   <li>锁内重查医生当天该时段启用排班；无排班抛 40000，余量 &lt;=0 抛 40900</li>
     *   <li>院方 book 成功后用原子 UPDATE 扣减 remaining_slots；影响行数为 0
     *       说明并发被抢完，调用 adapter.cancel(externalNo) 回滚院方单号并抛 40900</li>
     *   <li>落库时写入 doctorId 与 doctorName 姓名快照</li>
     * </ul>
     *
     * @param userId 当前登录用户 id（来自 JWT）
     * @param req    建单请求
     * @return 已落库的预约单
     * @throws BizException 40000 院区/医生/科室不匹配；40900 号源已满或不存在；40903 等锁超时/被中断
     */
    public BookingOrder create(long userId, BookingRequest req) {
        HospitalAdapter adapter = adapters.of(req.hospitalCode());

        /*
         * 指定医生（可选）：先校验医生归属，再推导上午/下午时段。
         * 具体的排班余量在锁内重查 —— 锁外读到的数字可能在等待期间已被别人改掉。
         */
        Doctor doctor = null;
        Doctor autoDoctor = null;
        if (req.doctorId() != null) {
            doctor = doctorMapper.selectById(req.doctorId());
            if (doctor == null || !Boolean.TRUE.equals(doctor.getEnabled())) {
                throw new BizException(40000, "医生不存在或已停诊");
            }
            if (!req.hospitalCode().equals(doctor.getHospitalCode())) {
                throw new BizException(40000, "所选医生不属于该院区");
            }
            Department doctorDept = departmentMapper.selectById(doctor.getDepartmentId());
            if (doctorDept == null || !req.department().equals(doctorDept.getName())) {
                throw new BizException(40000, "所选医生不属于该科室");
            }
        } else {
            // 不传医生时自动归属：该院区该科室启用医生里 id 最小的第一位
            autoDoctor = autoAssignDoctor(req.hospitalCode(), req.department());
        }
        final Doctor chosenDoctor = doctor;
        final Doctor autoDoctorFinal = autoDoctor;

        String key = lockKey(req.hospitalCode(), req.department(), req.visitTime());

        /*
         * computeIfAbsent 而不是 get + put：后者在并发首次进入时
         * 会各自 new 一把锁，两人各拿一把、互不互斥 —— 锁"看起来在，
         * 实际没生效"，是最难察觉的一类并发 bug。
         * computeIfAbsent 对同一个 key 是原子的，保证全场只有一把。
         */
        ReentrantLock lock = slotLocks.computeIfAbsent(key, k -> new ReentrantLock());

        boolean acquired;
        try {
            acquired = lock.tryLock(LOCK_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(40903, "预约请求被中断，请稍后重试");
        }

        if (!acquired) {
            /*
             * 没抢到锁：说明同一时段此刻正有别人在走"查号 → 下单 → 落库"，
             * 3 秒都没轮上，说明该时段此刻是热的。
             * 打出来的三项都是院区/科室/时段，属于公开的号源信息，不含患者数据，
             * 排障时需要它们才能判断"是不是某个热门时段被打爆了"。
             */
            log.warn("号源锁等待超时 hospital={} department={} visitTime={} waitedMs={}",
                    req.hospitalCode(), req.department(), req.visitTime(), LOCK_WAIT_MILLIS);
            throw new BizException(40903, "该时段正在被其他人预约，请稍后重试");
        }

        try {
            BookingOrder created = transactionTemplate.execute(status -> {
            /*
             * 锁内重查：这是防超卖的关键一步。
             * 必须用 querySlots（已扣本地订单）而不是 adapter.querySlots，
             * 后者给的是院方视角的余量，看不到我们已经下过的单。
             */
            var matched = querySlots(req.hospitalCode(), req.department(), req.visitTime().toLocalDate())
                    .stream()
                    .filter(s -> s.visitTime().equals(req.visitTime()))
                    .findFirst();

            /*
             * ============ 「时段不存在」和「时段满了」必须分开 ============
             *
             * 第一版用 `orElse(0)` 把两者合并，然后统一报"该时段号源已满"。
             * 实测发现这会误导：客户端传了一个号表里根本没有的时间
             * （比如号源只有 08:30 和 14:00，却请求 09:00），
             * 用户看到"已满"，会去换别的时间反复试 —— 而真正的问题是
             * **那个时间从来就不存在**，再试也不会成功。
             *
             * 两种情况的正确指引完全不同：
             *   · 不存在 → 刷新号源列表，从里面挑一个
             *   · 已满   → 换一个时段
             * 对患者来说都是"换时间"，但对我们排查和对上游对齐是两件事。
             */
            if (matched.isEmpty()) {
                log.info("请求的时段不在号源中 hospital={} department={} visitTime={}",
                        req.hospitalCode(), req.department(), req.visitTime());
                throw new BizException(40900,
                        "这个时段已经不可预约了（可能已放完或被院方撤号），请刷新号源后重新选择。");
            }

            if (matched.get().remaining() <= 0) {
                log.info("号源已无余量，拒绝下单 hospital={} department={} visitTime={}",
                        req.hospitalCode(), req.department(), req.visitTime());
                throw new BizException(40900, "该时段号源已满，请换一个时间");
            }

            /*
             * 指定医生：锁内重查该医生当天该时段的排班。
             * 锁外读到的 remaining 只用于展示，真正下单必须以锁内这份为准。
             */
            DoctorSchedule schedule = chosenDoctor == null ? null : requireSchedule(chosenDoctor.getId(), req.visitTime());
            if (schedule != null && (schedule.getRemainingSlots() == null || schedule.getRemainingSlots() <= 0)) {
                throw new BizException(40900, "该医生该时段号源已满");
            }

            HospitalAdapter.BookingResult result = adapter.book(req.department(), req.visitTime());
            if (!result.ok()) {
                // 原样带出院方给的原因：用户需要知道"是满了"还是"系统坏了"
                throw new BizException(40900, result.message());
            }

            /*
             * 医生号源扣减用原子 UPDATE（remaining_slots > 0 才减）。
             * 影响行数为 0 说明并发下已被其他人抢完：把刚刚拿到的院方单号
             * 退掉，不能让本地少一个号却让院方多占一个。
             */
            if (schedule != null) {
                int affected = scheduleMapper.decrementRemaining(schedule.getId());
                if (affected == 0) {
                    // 本地号源已空而院方已出单：先退院方单号，再抛 409 让本事务回滚
                    adapter.cancel(result.externalNo());
                    throw new BizException(40900, "该医生该时段号源已满");
                }
            }

            BookingOrder order = new BookingOrder();
            order.setUserId(userId);
            order.setMemberId(memberService.resolveCurrent(userId));
            order.setVersion(0);
            order.setHospitalCode(req.hospitalCode());
            order.setDepartment(req.department());
            order.setVisitTime(req.visitTime());
            order.setStatus(BookingOrder.STATUS_CREATED);
            order.setExternalOrderNo(result.externalNo());
            order.setRemark(req.remark());
            order.setDoctorScheduleId(schedule == null ? null : schedule.getId());
            Doctor chosen = chosenDoctor != null ? chosenDoctor : autoDoctorFinal;
            if (chosen != null) {
                // 落库医生 id 与姓名快照：医生以后改名/删除，历史预约仍能显示当时的姓名
                order.setDoctorId(chosen.getId());
                order.setDoctorName(chosen.getName());
            }
            bookingMapper.insert(order);

            log.info("建预约单 id={} hospital={} external={}",
                    order.getId(), req.hospitalCode(), result.externalNo());
            return order;
            });
            return Objects.requireNonNull(created, "预约事务未返回结果");
        } finally {
            lock.unlock();
            /*
             * ============ 锁的清理（不做这一步 map 会无限增长） ============
             *
             * 锁表的 key 里带 visitTime，而时段是**无限多**的：
             * 每天 × 每个科室 × 每个 30 分钟时段。只 put 不 remove，
             * 跑几个月就是几万个永不释放的 ReentrantLock 常驻堆里 ——
             * 典型的慢性内存泄漏：上线时毫无异样，某天开始 GC 抖动，
             * 而且堆转储里全是一堆看着"无害"的小对象。
             *
             * 为什么必须在 unlock() 之后才 remove：
             *   ReentrantLock 允许按同一线程重入，但只要还有任何线程持有，
             *   过早 remove 会让后来的线程拿到一把**新的**锁 ——
             *   旧锁仍有持有者，新锁无人持有，两把锁保护同一个时段，
             *   等于锁失效。所以顺序只能是"先放锁，再看还有没有人排队"。
             *
             * 为什么还要判 hasQueuedThreads()：unlock 之后、remove 之前的
             * 这一小段时间里，可能有线程已经通过 tryLock 排上了队。
             * 把它删掉，排队者醒来时用的是旧锁对象，而删掉后新来的人
             * 会 computeIfAbsent 出另一把新锁 —— 同样是两把锁并存。
             * 所以只在"无人排队"时才删；有人排队就留着，等他自己释放时再删。
             *
             * 注意：remove(key, lock) 而不是 remove(key)。前者只在
             * 当前映射值仍是这把锁时才删，避免误删别的线程刚重建的新锁。
             * 这也是 javac 层面看不出来的地方 —— 一个真实存在的竞态。
             */
            if (!lock.isHeldByCurrentThread() && !lock.hasQueuedThreads()) {
                slotLocks.remove(key, lock);
            }
        }
    }

    /** 当前锁表规模，仅测试与排查用 —— 用来验证上面的清理逻辑真的生效 */
    public int activeLockCount() {
        return slotLocks.size();
    }

    /** 不传 doctorId 时按院区+科室自动归属启用医生（按 id 升序取第一）。 */
    private Doctor autoAssignDoctor(String hospitalCode, String department) {
        Department dept = departmentMapper.selectOne(new LambdaQueryWrapper<Department>()
                .eq(Department::getHospitalCode, hospitalCode)
                .eq(Department::getName, department)
                .last("LIMIT 1"));
        if (dept == null) return null;
        return doctorMapper.selectOne(new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getHospitalCode, hospitalCode)
                .eq(Doctor::getDepartmentId, dept.getId())
                .eq(Doctor::getEnabled, true)
                .orderByAsc(Doctor::getId)
                .last("LIMIT 1"));
    }

    /** 某院区某科室启用的接诊医生列表（挂号页选择医生用）。 */
    public List<Map<String, Object>> listDoctors(String hospitalCode, String department) {
        Department dept = departmentMapper.selectOne(new LambdaQueryWrapper<Department>()
                .eq(Department::getHospitalCode, hospitalCode)
                .eq(Department::getName, department)
                .last("LIMIT 1"));
        if (dept == null) return List.of();
        return doctorMapper.selectList(new LambdaQueryWrapper<Doctor>()
                        .eq(Doctor::getHospitalCode, hospitalCode)
                        .eq(Doctor::getDepartmentId, dept.getId())
                        .eq(Doctor::getEnabled, true)
                        .orderByAsc(Doctor::getId))
                .stream()
                .map(d -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id", d.getId());
                    m.put("name", d.getName());
                    m.put("title", d.getTitle());
                    m.put("specialty", d.getSpecialty());
                    m.put("hospitalCode", d.getHospitalCode());
                    m.put("department", dept.getName());
                    return m;
                })
                .toList();
    }

    private void requireReschedulable(BookingOrder order) {
        if (!BookingOrder.STATUS_CREATED.equals(order.getStatus())
                && !BookingOrder.STATUS_CONFIRMED.equals(order.getStatus())) {
            throw new BizException(40901, "当前预约状态不能改约");
        }
        if (order.getCheckinAt() != null) {
            throw new BizException(40901, "已签到，不能改约");
        }
    }

    public List<HospitalAdapter.Slot> rescheduleAlternatives(long userId, long id, LocalDate date) {
        BookingOrder order = get(userId, id);
        requireReschedulable(order);
        List<HospitalAdapter.Slot> slots = querySlots(order.getHospitalCode(), order.getDepartment(), date)
                .stream()
                .filter(slot -> slot.remaining() > 0 && !slot.visitTime().equals(order.getVisitTime()))
                .toList();
        if (order.getDoctorScheduleId() == null || slots.isEmpty()) {
            return slots;
        }
        List<DoctorSchedule> schedules = availableSchedules(order.getDoctorId(), date);
        return slots.stream()
                .filter(slot -> schedules.stream().anyMatch(schedule ->
                        schedule.getPeriod().equals(period(slot.visitTime()))
                                && (schedule.getId().equals(order.getDoctorScheduleId())
                                || schedule.getRemainingSlots() > 0)))
                .toList();
    }

    /**
     * 改约：换就诊时间（可选换同院区同科室医生）。
     * 占用新号后先在事务内确认本地更新可写，再取消院方旧号。
     * 取消失败时退回新号并回滚本地事务。
     */
    public BookingOrder reschedule(long userId, long id, RescheduleRequest req) {
        BookingOrder order = get(userId, id, true);
        requireReschedulable(order);
        LocalDateTime newVisitTime = req.visitTime();
        if (!newVisitTime.isAfter(LocalDateTime.now())) {
            throw new BizException(40001, "新的就诊时间必须在将来");
        }

        Doctor newDoctor = null;
        if (req.doctorId() != null) {
            newDoctor = doctorMapper.selectById(req.doctorId());
            if (newDoctor == null || !Boolean.TRUE.equals(newDoctor.getEnabled())) {
                throw new BizException(40000, "医生不存在或已停诊");
            }
            if (!order.getHospitalCode().equals(newDoctor.getHospitalCode())) {
                throw new BizException(40000, "所选医生不属于该院区");
            }
            Department doctorDept = departmentMapper.selectById(newDoctor.getDepartmentId());
            if (doctorDept == null || !order.getDepartment().equals(doctorDept.getName())) {
                throw new BizException(40000, "所选医生不属于该科室");
            }
        }
        Long targetDoctorId = newDoctor != null ? newDoctor.getId() : order.getDoctorId();
        String targetDoctorName = newDoctor != null ? newDoctor.getName() : order.getDoctorName();
        boolean sameTime = newVisitTime.equals(order.getVisitTime());
        boolean sameDoctor = java.util.Objects.equals(targetDoctorId, order.getDoctorId());
        if (sameTime && sameDoctor) {
            return order;
        }
        Long oldScheduleId = order.getDoctorScheduleId();
        DoctorSchedule targetSchedule = newDoctor != null || oldScheduleId != null
                ? requireSchedule(targetDoctorId, newVisitTime)
                : null;
        Long targetScheduleId = targetSchedule == null ? null : targetSchedule.getId();
        boolean scheduleChanged = !java.util.Objects.equals(oldScheduleId, targetScheduleId);
        if (sameTime) {
            BookingOrder updated = transactionTemplate.execute(status -> {
                if (scheduleChanged) {
                    moveSchedule(oldScheduleId, targetScheduleId);
                    order.setDoctorScheduleId(targetScheduleId);
                }
                order.setDoctorId(targetDoctorId);
                order.setDoctorName(targetDoctorName);
                if (bookingMapper.updateById(order) == 0) {
                    throw new BizException(40905, "这张预约单刚刚被其他操作修改过，请刷新后重试。");
                }
                return order;
            });
            return Objects.requireNonNull(updated, "改约事务未返回结果");
        }

        HospitalAdapter adapter = adapters.of(order.getHospitalCode());
        String key = lockKey(order.getHospitalCode(), order.getDepartment(), newVisitTime);
        ReentrantLock lock = slotLocks.computeIfAbsent(key, k -> new ReentrantLock());
        boolean acquired;
        try {
            acquired = lock.tryLock(LOCK_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(40903, "改约请求被中断，请稍后重试");
        }
        if (!acquired) {
            throw new BizException(40903, "该时段正在被其他人预约，请稍后重试");
        }
        try {
            BookingOrder updated = transactionTemplate.execute(status -> {
            var matched = querySlots(order.getHospitalCode(), order.getDepartment(),
                    newVisitTime.toLocalDate())
                    .stream()
                    .filter(s -> s.visitTime().equals(newVisitTime))
                    .findFirst();
            if (matched.isEmpty()) {
                throw new BizException(40900, "新的时段不在号源中，请刷新后重新选择");
            }
            if (matched.get().remaining() <= 0) {
                throw new BizException(40900, "新的时段号源已满，请换一个时间");
            }
            if (scheduleChanged) {
                moveSchedule(oldScheduleId, targetScheduleId);
            }
            HospitalAdapter.BookingResult booked = adapter.book(order.getDepartment(), newVisitTime);
            if (!booked.ok()) {
                throw new BizException(40900, "改约失败：" + booked.message());
            }
            LocalDateTime oldTime = order.getVisitTime();
            String oldExternalNo = order.getExternalOrderNo();
            order.setVisitTime(newVisitTime);
            order.setExternalOrderNo(booked.externalNo());
            order.setDoctorId(targetDoctorId);
            order.setDoctorName(targetDoctorName);
            order.setDoctorScheduleId(targetScheduleId);
            try {
                if (bookingMapper.updateById(order) == 0) {
                    throw new BizException(40905, "预约单已被其他操作修改，请刷新后重试");
                }
                HospitalAdapter.BookingResult oldCancelled = adapter.cancel(oldExternalNo);
                if (!oldCancelled.ok()) {
                    throw new BizException(40902, "原预约取消失败，改约未完成：" + oldCancelled.message());
                }
            } catch (RuntimeException ex) {
                try {
                    if (!adapter.cancel(booked.externalNo()).ok()) {
                        log.warn("改约补偿失败 order={} newExternal={}", id, booked.externalNo());
                    }
                } catch (RuntimeException failure) {
                    ex.addSuppressed(failure);
                    log.warn("改约补偿异常 order={} newExternal={}", id, booked.externalNo(), failure);
                }
                throw ex;
            }
            log.info("改约成功 order={} {} -> {}", id, oldTime, newVisitTime);
            return order;
            });
            return Objects.requireNonNull(updated, "改约事务未返回结果");
        } finally {
            lock.unlock();
            if (!lock.isHeldByCurrentThread() && !lock.hasQueuedThreads()) {
                slotLocks.remove(key, lock);
            }
        }
    }

    private DoctorSchedule requireSchedule(long doctorId, LocalDateTime time) {
        return availableSchedules(doctorId, time.toLocalDate()).stream()
                .filter(schedule -> period(time).equals(schedule.getPeriod()))
                .findFirst()
                .orElseThrow(() -> new BizException(40000, "该医生当天该时段没有排班"));
    }

    private List<DoctorSchedule> availableSchedules(long doctorId, LocalDate date) {
        return scheduleMapper.selectList(
                new LambdaQueryWrapper<DoctorSchedule>()
                        .eq(DoctorSchedule::getDoctorId, doctorId)
                        .eq(DoctorSchedule::getWorkDate, date)
                        .eq(DoctorSchedule::getEnabled, true)
                        .orderByAsc(DoctorSchedule::getId));
    }

    private String period(LocalDateTime time) {
        return time.getHour() < 12 ? "AM" : "PM";
    }

    private void moveSchedule(Long oldScheduleId, Long targetScheduleId) {
        if (targetScheduleId != null && scheduleMapper.decrementRemaining(targetScheduleId) == 0) {
            throw new BizException(40900, "该医生该时段号源已满");
        }
        if (oldScheduleId != null) {
            scheduleMapper.incrementRemaining(oldScheduleId);
        }
    }

    /**
     * 自助签到：记下"患者说他已经到医院了"这个时间点。
     *
     * <p><b>它不改状态</b>。签到之后单子仍是 CONFIRMED ——
     * 签到不是流程状态，只是一个时间戳。把它做成状态会让
     * "能不能取消""还能不能改约"这些判断全部多一个分支，
     * 而那些判断跟"人到没到"其实没有关系。
     *
     * <p><b>幂等</b>：已经有 checkinAt 就直接返回，不覆盖。
     * 理由见 Controller 的注释（多点两下不该让估算来回跳）。
     *
     * <p>已取消的单不允许签到：那个号已经不在他名下了，
     * 签到一个无效的单只会让他到诊室时才发现问题。
     */
    @Transactional
    public BookingOrder checkIn(long userId, long id) {
        BookingOrder order = get(userId, id);

        if (BookingOrder.STATUS_CANCELLED.equals(order.getStatus())) {
            throw new BizException(40904, "这个预约已经取消了，无法签到。请现场挂号或到分诊台咨询。");
        }

        if (order.getCheckinAt() != null) {
            // 已经签过，原样返回 —— 幂等
            return order;
        }

        order.setCheckinAt(LocalDateTime.now());
        if (bookingMapper.updateById(order) == 0) {
            throw new BizException(40905, "预约单已被其他操作修改，请刷新后重试");
        }
        log.info("患者自助签到 order={} hospital={}", id, order.getHospitalCode());
        return order;
    }

    /**
     * 撤销自助签到：把本地记录的 checkinAt 清回 NULL。
     *
     * <p>与 {@link #checkIn} 一样幂等：本来就没签到直接返回原单。
     * 已完成/已取消的单不允许再改签到记录。MyBatis-Plus 的 updateById
     * 默认忽略 null 字段，所以这里用 LambdaUpdateWrapper 显式 set(checkinAt, null)，
     * 否则接口看着成功、刷新后又回来了。
     */
    @Transactional
    public BookingOrder undoCheckIn(long userId, long id) {
        BookingOrder order = get(userId, id);

        if (BookingOrder.STATUS_COMPLETED.equals(order.getStatus())
                || BookingOrder.STATUS_CANCELLED.equals(order.getStatus())) {
            throw new BizException(40904, "这个预约已结束，不能再撤销到院记录。");
        }
        if (order.getCheckinAt() == null) {
            return order;
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = bookingMapper.update(null, new LambdaUpdateWrapper<BookingOrder>()
                .eq(BookingOrder::getId, id)
                .eq(BookingOrder::getUserId, userId)
                .eq(BookingOrder::getVersion, order.getVersion())
                .set(BookingOrder::getCheckinAt, null)
                .set(BookingOrder::getVersion, order.getVersion() + 1)
                .set(BookingOrder::getUpdatedAt, now));
        if (updated == 0) {
            throw new BizException(40905, "这张预约单刚刚被其他操作修改过，请刷新后重试。");
        }

        order.setCheckinAt(null);
        order.setVersion(order.getVersion() + 1);
        order.setUpdatedAt(now);
        log.info("患者撤销自助签到 order={} hospital={}", id, order.getHospitalCode());
        return order;
    }

    /**
     * 状态迁移（确认 / 完成 / 取消）。
     *
     * <p>事务方法。先通过 {@link #get(long, long)} 做归属校验（非本人或不存在抛 40400），
     * 再按 {@link #TRANSITIONS} 校验迁移合法性，非法迁移抛 40901。
     * 取消是唯一需要回问院方的迁移：先调用院方 cancel，失败抛 40902 且不改本地状态，
     * 避免出现“本地已取消、院方仍占号”的不一致。只有院方成功后才更新本地状态。
     *
     * @param userId 当前登录用户 id（用于归属校验）
     * @param id     预约单 id
     * @param target 目标状态（CREATED/CONFIRMED/COMPLETED/CANCELLED 中的合法目标）
     * @return 更新后的预约单
     * @throws BizException 40400 订单不存在/无权；40901 非法状态迁移；40902 院方取消失败
     */
    @Transactional
    public BookingOrder changeStatus(long userId, long id, String target) {
        BookingOrder order = get(userId, id, true);
        String current = order.getStatus();

        Set<String> allowed = TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BizException(40901,
                    "当前状态（" + label(current) + "）不能变成" + label(target));
        }

        order.setStatus(target);
        if (bookingMapper.updateById(order) == 0) {
            throw new BizException(40905, "预约单已被其他操作修改，请刷新后重试");
        }
        if (BookingOrder.STATUS_CANCELLED.equals(target)) {
            moveSchedule(order.getDoctorScheduleId(), null);
            HospitalAdapter adapter = adapters.of(order.getHospitalCode());
            HospitalAdapter.BookingResult r = adapter.cancel(order.getExternalOrderNo());
            if (!r.ok()) {
                throw new BizException(40902, "院方取消失败：" + r.message());
            }
        }

        log.info("预约单 {} 状态 {} -> {}", id, current, target);
        return order;
    }

    private String label(String status) {
        return switch (status == null ? "" : status) {
            case BookingOrder.STATUS_CREATED -> "待确认";
            case BookingOrder.STATUS_CONFIRMED -> "已确认";
            case BookingOrder.STATUS_COMPLETED -> "已完成";
            case BookingOrder.STATUS_CANCELLED -> "已取消";
            default -> status;
        };
    }
}
