package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DoctorRequest;
import com.zhidao.dto.DoctorScheduleRequest;
import com.zhidao.entity.Department;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.DoctorSchedule;
import com.zhidao.entity.Hospital;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.DepartmentMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.DoctorScheduleMapper;
import com.zhidao.mapper.HospitalMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.AdminDoctorScheduleView;
import com.zhidao.vo.AdminDoctorView;
import com.zhidao.vo.DirectoryDoctorDetailView;
import com.zhidao.vo.DirectoryDoctorView;
import com.zhidao.vo.DirectorySlotView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 医生资料与排班业务。
 *
 * <p>职责分两块：
 * <ul>
 *   <li><b>公开目录</b>：启用医生列表、医生详情（含未来排班）与按日号源查询，
 *       供未登录用户浏览；停用或不存在医生统一返回 40400“医生不存在”。</li>
 *   <li><b>管理端维护</b>：医生分页/增改删及排班 CRUD。管理端接口由
 *       SecurityConfig 的 {@code /api/admin/** -> ADMIN} 保护；本类负责
 *       科室归属、绑定账号角色（必须为 DOCTOR）、时段与号源数量校验。</li>
 * </ul>
 *
 * <p>排班号源的扣减不在这里：预约下单时 {@link BookingService} 会在
 * 同一时段的锁内做原子 UPDATE（{@code decrementRemaining}），
 * 避免"读余量—减一—写回"的经典超卖窗口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorService {

    private static final long MAX_PAGE_SIZE = 100;
    private static final Set<String> PERIODS = Set.of("AM", "PM");
    private static final LocalTime AM_START = LocalTime.of(8, 30);
    private static final LocalTime PM_START = LocalTime.of(14, 0);

    private final DoctorMapper doctorMapper;
    private final DoctorScheduleMapper scheduleMapper;
    private final DepartmentMapper departmentMapper;
    private final HospitalMapper hospitalMapper;
    private final SysUserMapper userMapper;
    private final AdminScopeService scopeService;

    /* ============================ 公开目录 ============================ */

    /**
     * 公开医生列表：只返回启用的医生，按 id 升序。
     *
     * <p>公开接口，不要求登录。支持按院区编码、科室 id、关键词过滤；
     * 关键词以括号包裹 OR 条件匹配姓名/擅长/职称，避免 OR 绕过其他筛选。
     *
     * @param hospitalCode 可选院区编码
     * @param departmentId 可选科室 id
     * @param keyword      可选关键词（姓名/擅长/职称）
     * @return 医生目录视图列表
     */
    public List<DirectoryDoctorView> listPublicDoctors(String hospitalCode, Long departmentId, String keyword) {
        LambdaQueryWrapper<Doctor> qw = new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getEnabled, true);
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(Doctor::getHospitalCode, hospitalCode.trim());
        }
        if (departmentId != null) {
            qw.eq(Doctor::getDepartmentId, departmentId);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // and(...) 必须加括号：否则 OR 会把 enabled 等前置过滤条件一起绕过去
            qw.and(w -> w.like(Doctor::getName, kw)
                    .or().like(Doctor::getSpecialty, kw)
                    .or().like(Doctor::getTitle, kw));
        }
        qw.orderByAsc(Doctor::getId);

        List<Doctor> doctors = doctorMapper.selectList(qw);
        if (doctors.isEmpty()) return List.of();

        // 院区/科室名称一次查全后在内存映射，避免逐位医生 JOIN 或 N+1 查询
        Map<String, String> hospitalNames = hospitalNames();
        Map<Long, String> departmentNames = departmentNames();
        return doctors.stream()
                .map(d -> toDirectoryDoctor(d, hospitalNames, departmentNames))
                .toList();
    }

    /**
     * 医生详情（含未来排班）。
     *
     * <p>公开接口，不要求登录。医生不存在、已逻辑删除或已停用均抛 40400“医生不存在”；
     * 未来排班只取 enabled=1 且 workDate >= 今天的记录，按日期、时段升序，
     * 包含余量为 0 的时段以展示“已满”。
     *
     * @param id 医生 id
     * @return 医生详情与未来排班
     * @throws BizException 40400 医生不存在/已停用
     */
    public DirectoryDoctorDetailView getPublicDoctor(long id) {
        Doctor doctor = requireEnabledDoctor(id);
        Map<String, String> hospitalNames = hospitalNames();
        Map<Long, String> departmentNames = departmentNames();

        LocalDate today = LocalDate.now();
        List<DoctorSchedule> schedules = scheduleMapper.selectList(new LambdaQueryWrapper<DoctorSchedule>()
                .eq(DoctorSchedule::getDoctorId, id)
                .eq(DoctorSchedule::getEnabled, true)
                .ge(DoctorSchedule::getWorkDate, today)
                .orderByAsc(DoctorSchedule::getWorkDate)
                .orderByAsc(DoctorSchedule::getPeriod));

        return new DirectoryDoctorDetailView(
                doctor.getId(),
                doctor.getUserId(),
                doctor.getHospitalCode(),
                hospitalNames.getOrDefault(doctor.getHospitalCode(), doctor.getHospitalCode()),
                doctor.getDepartmentId(),
                departmentNames.get(doctor.getDepartmentId()),
                doctor.getName(),
                doctor.getTitle(),
                doctor.getSpecialty(),
                doctor.getIntro(),
                doctor.getEnabled(),
                schedules.stream().map(this::toSlotView).toList());
    }

    /**
     * 某医生某日可预约号源。
     *
     * <p>公开接口，不要求登录。医生不存在/停用抛 40400；date 缺省取今天，
     * 历史日期直接返回空列表；只返回启用且剩余号源大于 0 的记录，
     * 按时段排序（AM 在 PM 前），visitTime 由 08:30/14:00 推导。
     *
     * @param doctorId 医生 id
     * @param date     可选就诊日期，缺省今天
     * @return 可预约号源列表
     * @throws BizException 40400 医生不存在/已停用
     */
    public List<DirectorySlotView> listSlots(long doctorId, LocalDate date) {
        requireEnabledDoctor(doctorId);

        LocalDate today = LocalDate.now();
        LocalDate day = date == null ? today : date;
        // 过去的日期不可能再放号：返回空列表而不是抛错，调用方按“无号”展示
        if (day.isBefore(today)) {
            return List.of();
        }

        List<DoctorSchedule> schedules = scheduleMapper.selectList(new LambdaQueryWrapper<DoctorSchedule>()
                .eq(DoctorSchedule::getDoctorId, doctorId)
                .eq(DoctorSchedule::getWorkDate, day)
                .eq(DoctorSchedule::getEnabled, true)
                .gt(DoctorSchedule::getRemainingSlots, 0)
                .orderByAsc(DoctorSchedule::getPeriod));
        return schedules.stream().map(this::toSlotView).toList();
    }

    /* ============================ 管理端 · 医生 ============================ */

    /**
     * 管理端分页查询医生（含停用）。
     *
     * <p>仅由 ADMIN 端点调用。支持院区编码、科室 id、关键词（姓名/擅长/职称）
     * 过滤；按 id 倒序，page/size 裁剪在安全范围内（page>=1，size 1~100）。
     *
     * @param hospitalCode 可选院区编码
     * @param departmentId 可选科室 id
     * @param keyword      可选关键词
     * @param page         页码，从 1 开始
     * @param size         每页条数
     * @return 分页医生视图（含院区名、科室名）
     */
    public PageResult<AdminDoctorView> page(String hospitalCode, Long departmentId, String keyword,
                                            long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<Doctor> qw = new LambdaQueryWrapper<>();
        Set<String> scopedCodes = scopeService.current().effectiveFilter(hospitalCode);
        if (scopedCodes != null) {
            qw.in(Doctor::getHospitalCode, scopedCodes);
        }
        if (departmentId != null) {
            qw.eq(Doctor::getDepartmentId, departmentId);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 与公开目录一致：OR 条件必须包在 and(...) 内，避免绕过院区/科室过滤
            qw.and(w -> w.like(Doctor::getName, kw)
                    .or().like(Doctor::getSpecialty, kw)
                    .or().like(Doctor::getTitle, kw));
        }
        qw.orderByDesc(Doctor::getId);

        Page<Doctor> result = doctorMapper.selectPage(new Page<>(safePage, safeSize), qw);
        Map<String, String> hospitalNames = hospitalNames();
        Map<Long, String> departmentNames = departmentNames();
        List<AdminDoctorView> records = result.getRecords().stream()
                .map(d -> new AdminDoctorView(
                        d.getId(),
                        d.getUserId(),
                        d.getHospitalCode(),
                        hospitalNames.getOrDefault(d.getHospitalCode(), d.getHospitalCode()),
                        d.getDepartmentId(),
                        departmentNames.get(d.getDepartmentId()),
                        d.getName(),
                        d.getTitle(),
                        d.getSpecialty(),
                        d.getIntro(),
                        d.getEnabled()))
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 新建医生资料。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。校验院区存在、科室存在且属于该院区、
     * 姓名非空、userId（若传）存在且角色为 DOCTOR，失败均抛 40000。
     * enabled 缺省 true。
     *
     * @param req 医生创建请求
     * @return 新医生 id
     * @throws BizException 40000 院区/科室/账号校验不通过
     */
    @Transactional
    public Long create(DoctorRequest req) {
        AdminScope scope = scopeService.current();
        scope.requireAllowed(req.hospitalCode() == null ? null : req.hospitalCode().trim());
        if (!scope.platform() && req.userId() != null) {
            throw new BizException(40301, "医生账号绑定仅平台管理员可操作");
        }
        Validated v = validateDoctorRequest(req);
        Doctor d = new Doctor();
        applyDoctor(d, req, v);
        // 新建时未指定启用状态则默认启用
        if (d.getEnabled() == null) d.setEnabled(true);
        doctorMapper.insert(d);
        log.info("管理端新建医生 id={} hospital={} name={}", d.getId(), d.getHospitalCode(), d.getName());
        return d.getId();
    }

    /**
     * 更新医生资料。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。医生不存在抛 40400；院区/科室归属、
     * 姓名、绑定账号角色校验与新建相同（失败 40000）。enabled 为 null 时保留原状态。
     *
     * @param id  医生 id
     * @param req 医生更新请求
     * @throws BizException 40400 医生不存在；40000 院区/科室/账号校验不通过
     */
    @Transactional
    public void update(long id, DoctorRequest req) {
        Doctor d = doctorMapper.selectById(id);
        if (d == null) {
            throw new BizException(40400, "医生不存在");
        }
        AdminScope scope = scopeService.current();
        scope.requireAllowed(d.getHospitalCode());
        scope.requireAllowed(req.hospitalCode() == null ? null : req.hospitalCode().trim());
        if (!scope.platform() && !java.util.Objects.equals(req.userId(), d.getUserId())) {
            throw new BizException(40301, "医生账号绑定仅平台管理员可操作");
        }
        Validated v = validateDoctorRequest(req);
        applyDoctor(d, req, v);
        doctorMapper.updateById(d);
        log.info("管理端更新医生 id={}", id);
    }

    /**
     * 删除医生，同时逻辑删除其全部排班。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。医生不存在抛 40400；
     * 排班不留在库里成为无人可约的孤儿号源，避免重新启用时误约旧排班。
     *
     * @param id 医生 id
     * @throws BizException 40400 医生不存在
     */
    @Transactional
    public void delete(long id) {
        Doctor d = doctorMapper.selectById(id);
        if (d == null) {
            throw new BizException(40400, "医生不存在");
        }
        scopeService.current().requireAllowed(d.getHospitalCode());
        doctorMapper.deleteById(id);
        // 同事务内逻辑删除排班（MyBatis-Plus 的 delete 会按 @TableLogic 生成 UPDATE）
        scheduleMapper.delete(new LambdaQueryWrapper<DoctorSchedule>()
                .eq(DoctorSchedule::getDoctorId, id));
        log.info("管理端删除医生 id={}（含排班）", id);
    }

    /* ============================ 管理端 · 排班 ============================ */

    /**
     * 查询某医生的全部排班（含停用）。
     *
     * <p>仅由 ADMIN 端点调用。医生不存在抛 40400；按 workDate、period 升序返回。
     *
     * @param doctorId 医生 id
     * @return 排班列表
     * @throws BizException 40400 医生不存在
     */
    public List<AdminDoctorScheduleView> listSchedules(long doctorId) {
        scopeService.current().requireAllowed(requireDoctor(doctorId).getHospitalCode());
        List<DoctorSchedule> schedules = scheduleMapper.selectList(new LambdaQueryWrapper<DoctorSchedule>()
                .eq(DoctorSchedule::getDoctorId, doctorId)
                .orderByAsc(DoctorSchedule::getWorkDate)
                .orderByAsc(DoctorSchedule::getPeriod));
        return schedules.stream().map(s -> new AdminDoctorScheduleView(
                s.getId(), s.getDoctorId(), s.getWorkDate(), s.getPeriod(),
                s.getTotalSlots(), s.getRemainingSlots(), s.getEnabled())).toList();
    }

    /**
     * 新建医生排班。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。校验医生存在（不存在 40400）、
     * period 仅 AM/PM、号源非负且 remainingSlots <= totalSlots（否则 40000）；
     * enabled 缺省 true。
     *
     * @param req 排班创建请求
     * @return 新排班 id
     * @throws BizException 40400 医生不存在；40000 时段/号源校验不通过
     */
    @Transactional
    public Long createSchedule(DoctorScheduleRequest req) {
        validateScheduleRequest(req);
        scopeService.current().requireAllowed(requireDoctor(req.doctorId()).getHospitalCode());
        DoctorSchedule s = new DoctorSchedule();
        applySchedule(s, req);
        // 新建时未指定启用状态则默认启用
        if (s.getEnabled() == null) s.setEnabled(true);
        scheduleMapper.insert(s);
        log.info("管理端新建排班 id={} doctor={} date={} period={}",
                s.getId(), s.getDoctorId(), s.getWorkDate(), s.getPeriod());
        return s.getId();
    }

    /**
     * 更新排班。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。排班不存在抛 40400；
     * 医生存在性、period 仅 AM/PM、remainingSlots <= totalSlots 校验与新建一致
     * （医生不存在 40400，其余 40000）；enabled 为 null 时保留原状态。
     *
     * @param id  排班 id
     * @param req 排班更新请求
     * @throws BizException 40400 排班或医生不存在；40000 时段/号源校验不通过
     */
    @Transactional
    public void updateSchedule(long id, DoctorScheduleRequest req) {
        DoctorSchedule s = scheduleMapper.selectById(id);
        if (s == null) {
            throw new BizException(40400, "排班不存在");
        }
        validateScheduleRequest(req);
        scopeService.current().requireAllowed(requireDoctor(s.getDoctorId()).getHospitalCode());
        scopeService.current().requireAllowed(requireDoctor(req.doctorId()).getHospitalCode());
        applySchedule(s, req);
        scheduleMapper.updateById(s);
        log.info("管理端更新排班 id={}", id);
    }

    /**
     * 逻辑删除排班。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。排班不存在抛 40400；
     * 通过 {@code @TableLogic} 标记删除，公开号源接口随即不再返回。
     *
     * @param id 排班 id
     * @throws BizException 40400 排班不存在
     */
    @Transactional
    public void deleteSchedule(long id) {
        DoctorSchedule s = scheduleMapper.selectById(id);
        if (s == null) {
            throw new BizException(40400, "排班不存在");
        }
        scopeService.current().requireAllowed(requireDoctor(s.getDoctorId()).getHospitalCode());
        scheduleMapper.deleteById(id);
        log.info("管理端删除排班 id={}", id);
    }

    /* ============================ 内部辅助 ============================ */

    /** 医生请求校验后得到的规范化值（院区编码与去空白姓名），避免重复 trim */
    private record Validated(String hospitalCode, String name) {
    }

    /**
     * 校验医生请求的院区、科室归属、姓名与绑定账号。
     * 任一项不满足均抛 40000；所有校验在写库前完成，失败不会留下半成品数据。
     */
    private Validated validateDoctorRequest(DoctorRequest req) {
        String hospitalCode = req.hospitalCode() == null ? "" : req.hospitalCode().trim();
        Hospital hospital = hospitalMapper.selectOne(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getHospitalCode, hospitalCode));
        if (hospital == null) {
            throw new BizException(40000, "院区不存在");
        }
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "医生姓名不能为空");
        }
        if (req.departmentId() == null) {
            throw new BizException(40000, "所属科室不能为空");
        }
        Department dept = departmentMapper.selectById(req.departmentId());
        // 科室不仅要存在，还必须属于该院区：否则目录里会出现“院区 A 的医生挂院区 B 的科室”
        if (dept == null || !hospitalCode.equals(dept.getHospitalCode())) {
            throw new BizException(40000, "科室不存在或不属于该院区");
        }
        if (req.userId() != null) {
            SysUser user = userMapper.selectById(req.userId());
            // 只有医生账号才能绑定医生资料，避免把患者/管理员账号挂到医生工作台
            if (user == null || !"DOCTOR".equals(user.getRole())) {
                throw new BizException(40000, "绑定的用户不存在或不是医生账号");
            }
        }
        return new Validated(hospitalCode, name);
    }

    /** 把通过校验的请求字段写入实体；enabled 为 null 时保留实体原值 */
    private void applyDoctor(Doctor d, DoctorRequest req, Validated v) {
        d.setHospitalCode(v.hospitalCode());
        d.setDepartmentId(req.departmentId());
        d.setUserId(req.userId());
        d.setName(v.name());
        d.setTitle(req.title());
        d.setSpecialty(req.specialty());
        d.setIntro(req.intro());
        if (req.enabled() != null) {
            d.setEnabled(req.enabled());
        }
    }

    /**
     * 校验排班请求：医生必须存在（40400），日期非空、时段只能 AM/PM、
     * 号源非负且剩余号源不得大于总号源（否则 40000）。
     */
    private void validateScheduleRequest(DoctorScheduleRequest req) {
        if (req.doctorId() == null) {
            throw new BizException(40000, "医生不能为空");
        }
        // 医生不存在由 requireDoctor 抛 40400，与“参数不合法”的 40000 区分
        requireDoctor(req.doctorId());
        if (req.workDate() == null) {
            throw new BizException(40000, "排班日期不能为空");
        }
        if (req.period() == null || !PERIODS.contains(req.period())) {
            throw new BizException(40000, "时段只能是 AM 或 PM");
        }
        Integer total = req.totalSlots();
        Integer remaining = req.remainingSlots();
        if (total == null || remaining == null || total < 0 || remaining < 0) {
            throw new BizException(40000, "号源数量不能为负数");
        }
        // 剩余号源超过总号源会让“已满”判断永远不成立，必须在入口拦下
        if (remaining > total) {
            throw new BizException(40000, "剩余号源不能大于总号源");
        }
    }

    /** 把排班请求字段写入实体；enabled 为 null 时保留实体原值 */
    private void applySchedule(DoctorSchedule s, DoctorScheduleRequest req) {
        s.setDoctorId(req.doctorId());
        s.setWorkDate(req.workDate());
        s.setPeriod(req.period());
        s.setTotalSlots(req.totalSlots());
        s.setRemainingSlots(req.remainingSlots());
        if (req.enabled() != null) {
            s.setEnabled(req.enabled());
        }
    }

    /** 管理端场景下医生必须存在（未删除）；不存在抛 40400 */
    private Doctor requireDoctor(long id) {
        Doctor d = doctorMapper.selectById(id);
        if (d == null) {
            throw new BizException(40400, "医生不存在");
        }
        return d;
    }

    /** 公开场景下医生必须存在且启用；否则统一按“医生不存在”抛 40400，不泄露停用状态 */
    private Doctor requireEnabledDoctor(long id) {
        Doctor d = doctorMapper.selectById(id);
        if (d == null || !Boolean.TRUE.equals(d.getEnabled())) {
            throw new BizException(40400, "医生不存在");
        }
        return d;
    }

    /** 组装公开医生视图；院区/科室名查不到时院区回退编码、科室为空 */
    private DirectoryDoctorView toDirectoryDoctor(Doctor d,
                                                  Map<String, String> hospitalNames,
                                                  Map<Long, String> departmentNames) {
        return new DirectoryDoctorView(
                d.getId(),
                d.getUserId(),
                d.getHospitalCode(),
                hospitalNames.getOrDefault(d.getHospitalCode(), d.getHospitalCode()),
                d.getDepartmentId(),
                departmentNames.get(d.getDepartmentId()),
                d.getName(),
                d.getTitle(),
                d.getSpecialty(),
                d.getIntro(),
                d.getEnabled());
    }

    /**
     * 组装公开号源视图：AM 映射到 08:30、PM 映射到 14:00，
     * 与 {@link BookingService} 按小时推导的 period 约定保持一致。
     */
    private DirectorySlotView toSlotView(DoctorSchedule s) {
        LocalTime start = "AM".equals(s.getPeriod()) ? AM_START : PM_START;
        LocalDateTime visitTime = LocalDateTime.of(s.getWorkDate(), start);
        return new DirectorySlotView(
                s.getId(),
                s.getDoctorId(),
                s.getWorkDate(),
                s.getPeriod(),
                visitTime,
                s.getTotalSlots(),
                s.getRemainingSlots());
    }

    /** 院区编码 → 展示名映射（名称为空时回退编码），用于列表批量补齐名称 */
    private Map<String, String> hospitalNames() {
        return hospitalMapper.selectList(new LambdaQueryWrapper<Hospital>()).stream()
                .collect(Collectors.toMap(
                        Hospital::getHospitalCode,
                        h -> h.getName() == null ? h.getHospitalCode() : h.getName(),
                        (a, b) -> a));
    }

    /** 科室 id → 科室名映射，用于列表批量补齐名称 */
    private Map<Long, String> departmentNames() {
        return departmentMapper.selectList(new LambdaQueryWrapper<Department>()).stream()
                .collect(Collectors.toMap(
                        Department::getId,
                        Department::getName,
                        (a, b) -> a));
    }
}
