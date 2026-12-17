package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.ConsultationCreateRequest;
import com.zhidao.dto.ConsultationMessageRequest;
import com.zhidao.entity.Consultation;
import com.zhidao.entity.ConsultationMessage;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.ConsultationMapper;
import com.zhidao.mapper.ConsultationMessageMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.ConsultationDetailView;
import com.zhidao.vo.ConsultationView;
import com.zhidao.vo.MessageView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 在线咨询。
 *
 * <p>职责：患者发起咨询与收发消息；医生/管理员分页查看、回复与关闭会话。
 *
 * <p>业务边界：
 * <ul>
 *   <li>患者侧所有查询/发送都以 {@code CurrentUser.id()} 校验归属，
 *       别人的会话一律按 40400 处理，不泄露 id 是否存在。</li>
 *   <li>医生端为课程演示口径：可查看全部咨询，不按 doctor 绑定强过滤 ——
 *       演示账号绑定在医生资料 1，但种子咨询指向医生 3，强过滤会让医生端
 *       看不到数据。</li>
 *   <li>会话关闭（CLOSED）后，患者发送与医生回复均抛 40900。</li>
 * </ul>
 *
 * <p>事务：创建会话、发送消息、回复、关闭等写操作均在 {@code @Transactional}
 * 方法内完成；读取方法不加事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsultationService {

    private static final long MAX_PAGE_SIZE = 100;

    private final ConsultationMapper consultationMapper;
    private final ConsultationMessageMapper messageMapper;
    private final SysUserMapper userMapper;

    /* ============================ 患者端 ============================ */

    /**
     * 患者发起一条新咨询，并在同一事务内写入首条患者消息。
     *
     * <p>校验 {@code req.doctorId()} 对应医生存在且 enabled=1，否则抛
     * 40400“医生不存在”。symptom 去除首尾空白后为空时，首条消息写入默认
     * 文案“患者提交了咨询”。
     *
     * @param userId 当前患者 sys_user.id（来自 CurrentUser.id()）
     * @param req    创建请求（标题必填、症状可选）
     * @return 新建会话 id
     * @throws BizException 40400 医生不存在或已停用
     */
    @Transactional
    public long create(long userId, ConsultationCreateRequest req) {
        ConsultationMapper.DoctorInfo doctor = consultationMapper.selectDoctorInfo(req.doctorId());
        if (doctor == null || doctor.getEnabled() == null || doctor.getEnabled() != 1) {
            throw new BizException(40400, "医生不存在");
        }

        String symptom = trimToNull(req.symptom());
        Consultation c = new Consultation();
        c.setUserId(userId);
        c.setDoctorId(req.doctorId());
        c.setTitle(req.title().trim());
        c.setSymptom(symptom);
        c.setStatus(Consultation.STATUS_OPEN);
        consultationMapper.insert(c);

        // 首条消息携带症状描述；没有症状时也写入一条占位，保证会话非空
        ConsultationMessage first = new ConsultationMessage();
        first.setConsultationId(c.getId());
        first.setSenderId(userId);
        first.setSenderRole(ConsultationMessage.ROLE_PATIENT);
        first.setContent(symptom != null ? symptom : "患者提交了咨询");
        messageMapper.insert(first);

        log.info("患者发起在线咨询 consultationId={} doctorId={}", c.getId(), c.getDoctorId());
        return c.getId();
    }

    /**
     * 查询当前患者的全部咨询摘要。
     *
     * <p>按最后更新时间倒序、id 倒序排列；每条附带医生姓名、最后一条消息与
     * 消息总数（逐条查询，课程数据量下可接受）。
     *
     * @param userId 当前患者 sys_user.id
     * @return 会话摘要列表
     */
    public List<ConsultationView> listMine(long userId) {
        List<Consultation> list = consultationMapper.selectList(
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getUserId, userId)
                        .orderByDesc(Consultation::getUpdatedAt)
                        .orderByDesc(Consultation::getId));
        return list.stream().map(this::toView).toList();
    }

    /**
     * 查询当前患者某条咨询的详情与完整消息列表。
     *
     * <p>归属校验：会话不存在或不属于当前患者一律抛 40400，避免枚举他人 id。
     *
     * @param userId 当前患者 sys_user.id
     * @param id     咨询 id
     * @return 会话详情（消息按 id 升序）
     * @throws BizException 40400 会话不存在或无权访问
     */
    public ConsultationDetailView detailMine(long userId, long id) {
        Consultation c = requireOwned(userId, id);
        return toDetail(c);
    }

    /**
     * 患者向自己的会话发送消息。
     *
     * <p>关键校验：内容 trim 后必须非空（否则 40001）；会话必须归属当前患者
     * （否则 40400）；会话必须为 OPEN（CLOSED 抛 40900）。事务内插入
     * PATIENT 消息并刷新会话 updatedAt。
     *
     * @param userId 当前患者 sys_user.id
     * @param id     咨询 id
     * @param req    消息内容请求
     * @return 新写入的消息视图
     * @throws BizException 40001 内容为空 / 40400 会话不存在 / 40900 会话已关闭
     */
    @Transactional
    public MessageView sendPatientMessage(long userId, long id, ConsultationMessageRequest req) {
        String content = requireContent(req.content());
        Consultation c = requireOwned(userId, id);
        if (!Consultation.STATUS_OPEN.equals(c.getStatus())) {
            throw new BizException(40900, "会话已关闭，无法继续发送");
        }

        ConsultationMessage m = new ConsultationMessage();
        m.setConsultationId(c.getId());
        m.setSenderId(userId);
        m.setSenderRole(ConsultationMessage.ROLE_PATIENT);
        m.setContent(content);
        messageMapper.insert(m);
        touch(c.getId());
        return toMessageView(m);
    }

    /* ============================ 医生 / 管理员端 ============================ */

    /**
     * 医生/管理员分页查询全部咨询，支持状态与关键词过滤。
     *
     * <p>分页参数夹紧：page 至少 1，size 限制在 1..100。status 只接受
     * OPEN / CLOSED（否则 40001）；keyword 同时匹配 title 与 symptom。
     * 演示口径下不按当前医生绑定过滤。
     *
     * @param status  可选状态过滤
     * @param keyword 可选关键词
     * @param page    页码
     * @param size    每页条数
     * @return 分页会话摘要
     * @throws BizException 40001 非法的状态值
     */
    public PageResult<ConsultationView> pageForStaff(
            String status, String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<Consultation> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(status)) {
            String normalized = status.trim().toUpperCase();
            if (!Consultation.STATUS_OPEN.equals(normalized)
                    && !Consultation.STATUS_CLOSED.equals(normalized)) {
                throw new BizException(40001, "状态只能是 OPEN 或 CLOSED");
            }
            qw.eq(Consultation::getStatus, normalized);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(Consultation::getTitle, kw)
                    .or().like(Consultation::getSymptom, kw));
        }
        qw.orderByDesc(Consultation::getUpdatedAt)
                .orderByDesc(Consultation::getId);

        Page<Consultation> result = consultationMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<ConsultationView> records = result.getRecords().stream()
                .map(this::toView)
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 医生/管理员查看任意会话详情。
     *
     * @param id 咨询 id
     * @return 会话详情（含完整消息列表）
     * @throws BizException 40400 会话不存在
     */
    public ConsultationDetailView detailForStaff(long id) {
        return toDetail(requireConsultation(id));
    }

    /**
     * 医生/管理员回复会话。
     *
     * <p>关键校验：内容 trim 后非空（40001）；会话存在（40400）且为 OPEN
     * （CLOSED 抛 40900）；发送者 sys_user.role 必须是 DOCTOR 或 ADMIN
     * （否则 40300）。senderRole 按账号实际角色写入，senderId 为
     * CurrentUser.id()。事务内插入消息并刷新会话 updatedAt。
     *
     * @param senderId 当前登录医生/管理员 sys_user.id
     * @param id       咨询 id
     * @param req      回复内容请求
     * @return 新写入的消息视图
     * @throws BizException 40001/40300/40400/40900
     */
    @Transactional
    public MessageView replyByStaff(long senderId, long id, ConsultationMessageRequest req) {
        String content = requireContent(req.content());
        Consultation c = requireConsultation(id);
        if (!Consultation.STATUS_OPEN.equals(c.getStatus())) {
            throw new BizException(40900, "会话已关闭，无法继续回复");
        }

        // 以数据库中的角色为准，防止前端/令牌角色与账号不一致时写错 senderRole
        SysUser sender = userMapper.selectById(senderId);
        String role = sender == null || sender.getRole() == null
                ? ""
                : sender.getRole().trim().toUpperCase();
        if (!ConsultationMessage.ROLE_DOCTOR.equals(role)
                && !ConsultationMessage.ROLE_ADMIN.equals(role)) {
            throw new BizException(40300, "没有回复咨询的权限");
        }

        ConsultationMessage m = new ConsultationMessage();
        m.setConsultationId(c.getId());
        m.setSenderId(senderId);
        m.setSenderRole(role);
        m.setContent(content);
        messageMapper.insert(m);
        touch(c.getId());
        return toMessageView(m);
    }

    /**
     * 关闭会话（仅医生/管理员可到达此方法，路径权限由 SecurityConfig 保证）。
     *
     * <p>会话不存在抛 40400；已经是 CLOSED 时直接返回以保持幂等；否则在同一
     * 事务内把状态置为 CLOSED 并刷新 updatedAt。
     *
     * @param id 咨询 id
     * @throws BizException 40400 会话不存在
     */
    @Transactional
    public void close(long id) {
        Consultation c = requireConsultation(id);
        if (Consultation.STATUS_CLOSED.equals(c.getStatus())) {
            return;
        }
        c.setStatus(Consultation.STATUS_CLOSED);
        c.setUpdatedAt(LocalDateTime.now());
        consultationMapper.updateById(c);
        log.info("在线咨询已关闭 consultationId={}", id);
    }

    /* ============================ 内部 ============================ */

    /**
     * 校验会话归属。
     *
     * <p>不存在与“存在但不属于当前患者”统一抛 40400：若返回 403，等于告诉
     * 调用方该 id 真实存在，可被用来枚举他人会话。
     */
    private Consultation requireOwned(long userId, long id) {
        Consultation c = consultationMapper.selectById(id);
        if (c == null || c.getUserId() == null || c.getUserId() != userId) {
            throw new BizException(40400, "会话不存在");
        }
        return c;
    }

    /** 按 id 取会话；不存在抛 40400（供医生/管理员端使用，不做归属限制） */
    private Consultation requireConsultation(long id) {
        Consultation c = consultationMapper.selectById(id);
        if (c == null) {
            throw new BizException(40400, "会话不存在");
        }
        return c;
    }

    /** 去除首尾空白后校验消息非空，否则抛 40001；返回 trim 后的内容 */
    private String requireContent(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BizException(40001, "消息内容不能为空");
        }
        return raw.trim();
    }

    /**
     * 仅更新会话的 updatedAt，用于新消息后刷新列表排序。
     *
     * <p>用 UpdateWrapper 只写一列，避免把并发读取到的旧 status 等字段整行覆盖。
     */
    private void touch(long consultationId) {
        consultationMapper.update(null, new LambdaUpdateWrapper<Consultation>()
                .eq(Consultation::getId, consultationId)
                .set(Consultation::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 组装列表摘要视图。
     *
     * <p>逐条查询最后一条消息与消息计数（N+1）；课程数据量下这是最直白的写法，
     * 查询的是当前用户自己的会话或演示分页，规模可控。
     */
    private ConsultationView toView(Consultation c) {
        ConsultationMessage last = messageMapper.selectOne(
                new LambdaQueryWrapper<ConsultationMessage>()
                        .eq(ConsultationMessage::getConsultationId, c.getId())
                        .orderByDesc(ConsultationMessage::getId)
                        .last("LIMIT 1"));
        Long count = messageMapper.selectCount(
                new LambdaQueryWrapper<ConsultationMessage>()
                        .eq(ConsultationMessage::getConsultationId, c.getId()));

        return new ConsultationView(
                c.getId(),
                c.getUserId(),
                patientName(c.getUserId()),
                c.getDoctorId(),
                doctorName(c.getDoctorId()),
                c.getTitle(),
                c.getSymptom(),
                c.getStatus(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                last == null ? null : last.getContent(),
                count == null ? 0 : count
        );
    }

    /** 组装详情视图：消息按 id 升序，lastMessage 取最后一条正文 */
    private ConsultationDetailView toDetail(Consultation c) {
        List<ConsultationMessage> messages = messageMapper.selectList(
                new LambdaQueryWrapper<ConsultationMessage>()
                        .eq(ConsultationMessage::getConsultationId, c.getId())
                        .orderByAsc(ConsultationMessage::getId));
        List<MessageView> views = messages.stream().map(this::toMessageView).toList();
        String last = messages.isEmpty() ? null : messages.get(messages.size() - 1).getContent();

        return new ConsultationDetailView(
                c.getId(),
                c.getUserId(),
                patientName(c.getUserId()),
                c.getDoctorId(),
                doctorName(c.getDoctorId()),
                c.getTitle(),
                c.getSymptom(),
                c.getStatus(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                last,
                messages.size(),
                views
        );
    }

    /** 单条消息转视图，发送者姓名按 senderId 查 sys_user 并做角色回退 */
    private MessageView toMessageView(ConsultationMessage m) {
        return new MessageView(
                m.getId(),
                m.getSenderId(),
                m.getSenderRole(),
                senderName(m.getSenderId(), m.getSenderRole()),
                m.getContent(),
                m.getCreatedAt()
        );
    }

    /** 患者展示名；用户记录缺失或姓名为空时回退为“患者 #id”，不编造姓名 */
    private String patientName(Long userId) {
        if (userId == null) {
            return "患者";
        }
        SysUser u = userMapper.selectById(userId);
        String name = displayNameOf(u);
        return name != null ? name : "患者 #" + userId;
    }

    /** 医生展示名；医生资料缺失时回退为“医生 #id” */
    private String doctorName(Long doctorId) {
        if (doctorId == null) {
            return "医生";
        }
        String name = consultationMapper.selectDoctorName(doctorId);
        return StringUtils.hasText(name) ? name : "医生 #" + doctorId;
    }

    /** 发送者展示名：优先取 sys_user 展示名/用户名，查不到时按角色回退 */
    private String senderName(Long senderId, String role) {
        SysUser u = senderId == null ? null : userMapper.selectById(senderId);
        String name = displayNameOf(u);
        if (name != null) {
            return name;
        }
        if (ConsultationMessage.ROLE_DOCTOR.equals(role)) {
            return "医生";
        }
        if (ConsultationMessage.ROLE_ADMIN.equals(role)) {
            return "管理员";
        }
        return "患者";
    }

    /** 优先 displayName，其次 username；都为空返回 null 由调用方回退 */
    private String displayNameOf(SysUser u) {
        if (u == null) {
            return null;
        }
        if (StringUtils.hasText(u.getDisplayName())) {
            return u.getDisplayName().trim();
        }
        return StringUtils.hasText(u.getUsername()) ? u.getUsername().trim() : null;
    }

    /** 空白字符串统一转为 null，避免把空串写入可选列 */
    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
