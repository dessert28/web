package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.ResourceRequest;
import com.zhidao.entity.ChatRoomMessage;
import com.zhidao.entity.Hospital;
import com.zhidao.entity.SharedResource;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.ChatRoomMessageMapper;
import com.zhidao.mapper.HospitalMapper;
import com.zhidao.mapper.SharedResourceMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.ChatMessageView;
import com.zhidao.vo.SharedResourceView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 院内公共服务：共享资源与院内聊天室。
 *
 * <p><b>职责</b>
 * <ul>
 *   <li>患者端：读取启用中的公共资源、读取某院区最近聊天消息、发送聊天消息；</li>
 *   <li>管理端：公共资源分页 / 增删改，聊天消息分页 / 逻辑删除。</li>
 * </ul>
 *
 * <p><b>业务与权限边界</b>
 * <ul>
 *   <li>患者端资源查询强制附加 {@code enabled=true}；管理端分页能看到全部状态；</li>
 *   <li>聊天室发送人身份（id / 姓名 / 角色）一律来自当前登录用户与用户表，
 *       绝不读取请求体里的 senderName / role；</li>
 *   <li>写操作加 {@code @Transactional}；管理端接口的 ADMIN 权限由
 *       {@code SecurityConfig} 统一拦截，本服务不重复做角色判断；</li>
 *   <li>删除均为逻辑删除，保留数据用于追溯。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PublicServiceService {

    /** 管理端分页单页上限，防止前端传入超大 size 一次拉空整张表 */
    private static final long MAX_PAGE_SIZE = 100;

    /** 公共资源数据访问 */
    private final SharedResourceMapper resourceMapper;

    /** 聊天室消息数据访问 */
    private final ChatRoomMessageMapper chatMessageMapper;

    /** 用户数据访问，用于发送消息时解析发送人展示名与角色 */
    private final SysUserMapper userMapper;

    /** 院区数据访问，用于发消息前校验院区编码真实存在 */
    private final HospitalMapper hospitalMapper;

    /* ============================ 患者端 / 公开 ============================ */

    /**
     * 患者端公共资源列表：只返回启用中的资源。
     *
     * <p><b>权限</b>：公开 GET 接口，未登录可读。医院端资源多为公开信息，
     * 因此不要求登录；但只暴露 {@code enabled=true} 的记录。
     *
     * <p><b>筛选</b>：院区、资源类型精确匹配（类型转大写），关键词匹配
     * 标题或简介；结果按院区编码、id 升序，保证同院区顺序稳定。
     *
     * @param hospitalCode 院区编码，可空表示全部院区
     * @param resourceType 资源类型，可空表示全部类型
     * @param keyword      标题 / 简介关键词，可空
     * @return 启用中的资源视图列表；无匹配时返回空列表
     */
    public List<SharedResourceView> listResources(String hospitalCode, String resourceType, String keyword) {
        LambdaQueryWrapper<SharedResource> qw = new LambdaQueryWrapper<SharedResource>()
                .eq(SharedResource::getEnabled, true);
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(SharedResource::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(resourceType)) {
            qw.eq(SharedResource::getResourceType, resourceType.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 括号由 and(...) 提供，避免 OR 绕过 enabled / 院区 / 类型过滤
            qw.and(w -> w.like(SharedResource::getTitle, kw)
                    .or().like(SharedResource::getDescription, kw));
        }
        qw.orderByAsc(SharedResource::getHospitalCode).orderByAsc(SharedResource::getId);
        return resourceMapper.selectList(qw).stream().map(this::toView).toList();
    }

    /**
     * 某院区最近 limit 条聊天消息，按 id 升序返回。
     *
     * <p><b>权限</b>：Security 默认要求登录。只读查询，不加事务。
     *
     * <p><b>截断逻辑</b>：先倒序取最近 N 条再翻转 —— 前端需要的是
     * “最新消息在底部”的聊天顺序，但截断必须从最新的一头开始，否则只能
     * 拿到最早的 50 条。{@code limit} 被夹到 1..100，空值按 50 处理，
     * 防止一次拉走全部历史消息。
     *
     * @param hospitalCode 院区编码，必填，空白抛 40001
     * @param limit        返回条数上限，允许为 null，最终夹到 1..100
     * @return 该院区最近消息，按 id 升序（旧消息在前、新消息在后）
     * @throws BizException 40001 院区编码为空
     */
    public List<ChatMessageView> listChatMessages(String hospitalCode, Integer limit) {
        if (!StringUtils.hasText(hospitalCode)) {
            throw new BizException(40001, "院区编码不能为空");
        }
        int safeLimit = Math.min(100, Math.max(1, limit == null ? 50 : limit));

        // LIMIT 只拼接校验后的整数，不存在 SQL 注入风险
        List<ChatRoomMessage> rows = new ArrayList<>(chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatRoomMessage>()
                        .eq(ChatRoomMessage::getHospitalCode, hospitalCode.trim())
                        .orderByDesc(ChatRoomMessage::getId)
                        .last("LIMIT " + safeLimit)));
        Collections.reverse(rows);
        return rows.stream().map(this::toView).toList();
    }

    /**
     * 以当前登录用户身份发送一条院内聊天室消息。
     *
     * <p><b>权限与归属</b>：接口要求登录；{@code userId} 由 Controller 从
     * JWT 取得，发送人姓名 / 角色从 {@code sys_user} 读取并快照到消息行，
     * 不接受客户端传入的发送人信息。
     *
     * <p><b>校验</b>：院区编码非空、正文 trim 后非空（否则 40001）；
     * 院区必须存在于 {@code hospital} 表（否则 40400）；用户不存在按
     * 登录失效处理（40100）。
     *
     * <p><b>事务</b>：加 {@code @Transactional} 保证写入原子性；单条 insert
     * 本身无需额外回滚逻辑，但保持写方法统一事务边界。
     *
     * @param userId       当前登录用户 id
     * @param hospitalCode 目标院区编码
     * @param content      消息正文
     * @return 新建消息视图（含自增 id 与 createdAt）
     * @throws BizException 40001 院区编码或消息内容为空；40400 院区不存在；
     *                      40100 当前用户不存在
     */
    @Transactional
    public ChatMessageView postChatMessage(long userId, String hospitalCode, String content) {
        String code = hospitalCode == null ? "" : hospitalCode.trim();
        if (code.isEmpty()) {
            throw new BizException(40001, "院区编码不能为空");
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BizException(40001, "消息内容不能为空");
        }

        // 院区是发送目标，必须真实存在；逻辑删除的院区会被自动过滤
        Long hospitalExists = hospitalMapper.selectCount(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getHospitalCode, code));
        if (hospitalExists == null || hospitalExists <= 0) {
            throw new BizException(40400, "院区不存在");
        }

        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(40100, "登录已失效，请重新登录");
        }

        ChatRoomMessage m = new ChatRoomMessage();
        m.setHospitalCode(code);
        m.setSenderId(userId);
        // 展示名优先用 displayName；为空时回退登录名，保证消息总有可读发送人
        m.setSenderName(StringUtils.hasText(user.getDisplayName())
                ? user.getDisplayName().trim()
                : user.getUsername());
        m.setSenderRole(user.getRole());
        m.setContent(text);
        chatMessageMapper.insert(m);
        return toView(m);
    }

    /* ============================ 管理端 ============================ */

    /**
     * 管理端公共资源分页列表（返回全部启用 / 停用状态）。
     *
     * <p><b>权限</b>：接口位于 {@code /api/admin/**}，由 Security 统一要求
     * ADMIN 角色。只读分页查询，不加事务。
     *
     * <p><b>筛选与分页</b>：院区、类型精确匹配（类型转大写），关键词匹配
     * 标题或简介；page / size 被夹到合法范围（page≥1，1≤size≤100）；
     * 结果按 id 倒序，最新创建的在前。
     *
     * @param hospitalCode 院区编码，可空
     * @param resourceType 资源类型，可空
     * @param keyword      标题 / 简介关键词，可空
     * @param page         页码，从 1 开始
     * @param size         每页条数，最终夹到 1..100
     * @return 分页结果（记录 + 总数 + 实际页码 / 页大小）
     */
    public PageResult<SharedResourceView> pageResources(String hospitalCode, String resourceType,
                                                       String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<SharedResource> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(SharedResource::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(resourceType)) {
            qw.eq(SharedResource::getResourceType, resourceType.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 括号由 and(...) 提供，避免 OR 绕过其他筛选条件
            qw.and(w -> w.like(SharedResource::getTitle, kw)
                    .or().like(SharedResource::getDescription, kw));
        }
        qw.orderByDesc(SharedResource::getId);

        Page<SharedResource> result = resourceMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<SharedResourceView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 管理端新建公共资源。
     *
     * <p><b>权限</b>：由 {@code /api/admin/**} 的 ADMIN 规则保护。写操作加
     * {@code @Transactional}。标题 / 院区 / 类型非空校验在
     * {@link #applyResourceFields} 中完成，空白抛 40001（DTO 已拦截一部分，
     * 这里保证 Service 被其他入口复用时同样安全）。
     *
     * <p>{@code enabled} 为 null 时默认启用。
     *
     * @param req 资源请求体
     * @return 新建资源的主键 id
     * @throws BizException 40001 院区编码 / 标题 / 资源类型为空
     */
    @Transactional
    public Long createResource(ResourceRequest req) {
        SharedResource r = new SharedResource();
        applyResourceFields(r, req);
        r.setEnabled(req.enabled() == null || req.enabled());
        resourceMapper.insert(r);
        log.info("管理端新建公共资源 id={} hospitalCode={}", r.getId(), r.getHospitalCode());
        return r.getId();
    }

    /**
     * 管理端修改公共资源。
     *
     * <p><b>权限</b>：ADMIN。写操作加 {@code @Transactional}。
     * <b>校验</b>：资源不存在抛 40401；字段校验同新建（空值抛 40001）。
     * {@code enabled} 为 null 表示“本次不改启用状态”，保留数据库原值，
     * 其它字段按请求整体覆盖。
     *
     * @param id  资源 id
     * @param req 资源请求体
     * @throws BizException 40401 资源不存在；40001 院区编码 / 标题 / 类型为空
     */
    @Transactional
    public void updateResource(long id, ResourceRequest req) {
        SharedResource r = resourceMapper.selectById(id);
        if (r == null) {
            throw new BizException(40401, "资源不存在");
        }
        applyResourceFields(r, req);
        if (req.enabled() != null) {
            r.setEnabled(req.enabled());
        }
        resourceMapper.updateById(r);
        log.info("管理端修改公共资源 id={}", id);
    }

    /**
     * 管理端删除公共资源（逻辑删除）。
     *
     * <p><b>权限</b>：ADMIN。写操作加 {@code @Transactional}。
     * 先查存在再删除，不存在抛 40401，避免把重复删除当成成功。
     * 逻辑删除后患者端与管理端列表都不再返回该记录，行本身保留。
     *
     * @param id 资源 id
     * @throws BizException 40401 资源不存在
     */
    @Transactional
    public void deleteResource(long id) {
        if (resourceMapper.selectById(id) == null) {
            throw new BizException(40401, "资源不存在");
        }
        resourceMapper.deleteById(id);
        log.info("管理端删除公共资源 id={}", id);
    }

    /**
     * 管理端聊天室消息分页列表。
     *
     * <p><b>权限</b>：ADMIN。只读分页查询，不加事务。
     * <b>筛选</b>：院区精确匹配；关键词匹配消息内容或发送人姓名（括号包裹
     * OR，避免绕过院区过滤）；按 id 倒序，最新消息在前。page / size 同样
     * 做边界收敛。
     *
     * @param hospitalCode 院区编码，可空
     * @param keyword      消息内容 / 发送人关键词，可空
     * @param page         页码，从 1 开始
     * @param size         每页条数，最终夹到 1..100
     * @return 分页结果
     */
    public PageResult<ChatMessageView> pageChatMessages(String hospitalCode, String keyword,
                                                        long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<ChatRoomMessage> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(ChatRoomMessage::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 括号由 and(...) 提供，避免 OR 绕过院区过滤条件
            qw.and(w -> w.like(ChatRoomMessage::getContent, kw)
                    .or().like(ChatRoomMessage::getSenderName, kw));
        }
        qw.orderByDesc(ChatRoomMessage::getId);

        Page<ChatRoomMessage> result = chatMessageMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<ChatMessageView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 管理端删除聊天室消息（逻辑删除）。
     *
     * <p><b>权限</b>：ADMIN。写操作加 {@code @Transactional}。
     * 内容可能涉及合规追溯，因此只做逻辑删除；不存在的消息抛 40401。
     *
     * @param id 消息 id
     * @throws BizException 40401 消息不存在
     */
    @Transactional
    public void deleteChatMessage(long id) {
        if (chatMessageMapper.selectById(id) == null) {
            throw new BizException(40401, "消息不存在");
        }
        chatMessageMapper.deleteById(id);
        log.info("管理端删除聊天室消息 id={}", id);
    }

    /* ============================ 内部 ============================ */

    /**
     * 将请求体中的可编辑字段写入实体（新建 / 修改共用）。
     *
     * <p>统一做去空白与归一化：标题 / 类型 trim，类型转大写，空简介与
     * 空链接存 null；院区编码 / 标题 / 类型任一为空抛 40001（作为 DTO
     * 校验之外的 Service 层兜底）。不处理 {@code enabled}，由调用方决定
     * 新建默认值与更新保留策略。
     */
    private void applyResourceFields(SharedResource r, ResourceRequest req) {
        String code = req.hospitalCode() == null ? "" : req.hospitalCode().trim();
        if (code.isEmpty()) {
            throw new BizException(40001, "院区编码不能为空");
        }
        if (!StringUtils.hasText(req.title())) {
            throw new BizException(40001, "资源标题不能为空");
        }
        if (!StringUtils.hasText(req.resourceType())) {
            throw new BizException(40001, "资源类型不能为空");
        }
        r.setHospitalCode(code);
        r.setTitle(req.title().trim());
        r.setResourceType(req.resourceType().trim().toUpperCase());
        r.setDescription(StringUtils.hasText(req.description()) ? req.description().trim() : null);
        r.setUrl(StringUtils.hasText(req.url()) ? req.url().trim() : null);
    }

    /** 公共资源实体 → 视图投影 */
    private SharedResourceView toView(SharedResource r) {
        return new SharedResourceView(
                r.getId(), r.getHospitalCode(), r.getTitle(), r.getResourceType(),
                r.getDescription(), r.getUrl(), r.getEnabled(), r.getCreatedAt(), r.getUpdatedAt());
    }

    /** 聊天消息实体 → 视图投影 */
    private ChatMessageView toView(ChatRoomMessage m) {
        return new ChatMessageView(
                m.getId(), m.getHospitalCode(), m.getSenderId(), m.getSenderName(),
                m.getSenderRole(), m.getContent(), m.getCreatedAt());
    }
}
