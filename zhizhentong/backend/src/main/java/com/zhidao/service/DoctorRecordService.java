package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DoctorRecordRequest;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.MedicalRecordMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.DoctorRecordView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 医生端为患者补录就诊记录。
 *
 * <p>职责：校验目标用户存在且角色为 PATIENT，然后向 medical_record 插入一条
 * source 固定为 {@code DOCTOR} 的记录，与患者自己上传（UPLOAD）区分。路径权限
 * （仅医生/管理员）由 SecurityConfig 保证；本服务只负责业务校验与落库。
 *
 * <p>隐私边界：{@code ocrText} 只接受脱敏后的文本；原始扫描件/照片只存在
 * 患者浏览器本地，不得进入服务端。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorRecordService {

    /** 允许被补录病历的目标用户角色 */
    private static final String PATIENT = "PATIENT";

    /** 医生端补录来源标记，与患者自传的 UPLOAD 区分 */
    private static final String SOURCE_DOCTOR = "DOCTOR";

    /** 医生端列表分页上限，避免一次拉取整表 */
    private static final long MAX_PAGE_SIZE = 100;

    private final SysUserMapper userMapper;
    private final MedicalRecordMapper recordMapper;

    /**
     * 为指定患者补录一条就诊记录。
     *
     * <p>关键校验：userId 对应 sys_user 必须存在且 role=PATIENT，否则抛
     * 40401“患者不存在”（用户不存在也按 404 处理，不泄露 id 是否存在）。
     * 字符串字段做 trim，科室与原文/备注为空时写 null。所有写入在同一事务内。
     *
     * @param userId 目标患者 sys_user.id
     * @param req    就诊日期、院区、诊断摘要等（已由 Controller @Valid 校验）
     * @return 新建医疗记录 id
     * @throws BizException 40401 目标不是患者或不存在
     */
    @Transactional
    public long createRecord(long userId, DoctorRecordRequest req) {
        requirePatient(userId);

        MedicalRecord r = new MedicalRecord();
        r.setUserId(userId);
        applyFields(r, req);
        // 医生补录来源固定标记，前端可据此与患者上传记录区分
        r.setSource(SOURCE_DOCTOR);
        recordMapper.insert(r);

        log.info("医生补录就诊记录 userId={} hospital={} date={} recordId={}",
                userId, r.getHospitalCode(), r.getVisitDate(), r.getId());
        return r.getId();
    }

    /**
     * 分页查询指定患者的全部病历记录。
     *
     * <p>医生工作台的详情接口只返回最近 10 条；当医生需要查看完整病历时
     * 通过该接口按页加载。userId 必须对应 PATIENT，否则统一 40401。
     *
     * @param userId 目标患者 sys_user.id
     * @param page   页码，从 1 开始
     * @param size   每页条数，收敛到 1..100
     * @return 按就诊日期倒序的病历分页结果
     */
    public PageResult<DoctorRecordView> list(long userId, long page, long size) {
        requirePatient(userId);
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        Page<MedicalRecord> result = recordMapper.selectPage(new Page<>(safePage, safeSize),
                new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getUserId, userId)
                        .orderByDesc(MedicalRecord::getVisitDate)
                        .orderByDesc(MedicalRecord::getId));
        List<DoctorRecordView> records = result.getRecords().stream()
                .map(this::toView)
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 医生更新患者的一条病历记录。
     *
     * <p>只允许修改该患者名下的记录：recordId 不属于路径中的 userId 时
     * 统一返回 40402「病历不存在」，避免通过 id 探测其他患者的病历。
     * 记录的 source 与归属 userId 不随请求改变。
     *
     * @param userId   目标患者 sys_user.id
     * @param recordId 病历记录 id
     * @param req      修改后的就诊日期、院区、科室、诊断摘要与脱敏原文
     * @throws BizException 40401 患者不存在；40402 病历不存在或不属于该患者
     */
    @Transactional
    public void update(long userId, long recordId, DoctorRecordRequest req) {
        requirePatient(userId);
        MedicalRecord r = requirePatientRecord(userId, recordId);
        applyFields(r, req);
        recordMapper.updateById(r);
        log.info("医生修改就诊记录 userId={} recordId={}", userId, recordId);
    }

    /**
     * 医生删除（逻辑删除）患者的一条病历记录。
     *
     * <p>删除前同样校验记录归属，防止跨患者误删或越权。
     *
     * @param userId   目标患者 sys_user.id
     * @param recordId 病历记录 id
     * @throws BizException 40401 患者不存在；40402 病历不存在或不属于该患者
     */
    @Transactional
    public void delete(long userId, long recordId) {
        requirePatient(userId);
        requirePatientRecord(userId, recordId);
        recordMapper.deleteById(recordId);
        log.info("医生删除就诊记录 userId={} recordId={}", userId, recordId);
    }

    /** 把请求字段统一写入实体；更新与新增共用，保证两处口径一致 */
    private void applyFields(MedicalRecord r, DoctorRecordRequest req) {
        r.setHospitalCode(req.hospitalCode().trim());
        r.setVisitDate(req.visitDate());
        r.setDepartment(trimToNull(req.department()));
        r.setDiagnosisBrief(req.diagnosisBrief().trim());
        r.setOcrText(trimToNull(req.ocrText()));
    }

    /** 校验目标用户存在且角色为 PATIENT，否则 40401 */
    private SysUser requirePatient(long userId) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            // 用户不存在与非患者统一 40401，避免调用方用 id 枚举管理员/医生账号
            throw new BizException(40401, "患者不存在");
        }
        return u;
    }

    /** 校验病历存在且属于指定患者，否则 40402 */
    private MedicalRecord requirePatientRecord(long userId, long recordId) {
        MedicalRecord r = recordMapper.selectById(recordId);
        if (r == null || !Long.valueOf(userId).equals(r.getUserId())) {
            throw new BizException(40402, "病历不存在");
        }
        return r;
    }

    /** 实体转医生端完整病历视图 */
    private DoctorRecordView toView(MedicalRecord r) {
        return new DoctorRecordView(
                r.getId(),
                r.getVisitDate(),
                r.getHospitalCode(),
                r.getDepartment(),
                r.getDiagnosisBrief(),
                r.getOcrText(),
                r.getFileName(),
                r.getFileSize(),
                r.getSource(),
                r.getCreatedAt(),
                r.getUpdatedAt());
    }

    /** 空白字符串统一转为 null，避免把空串写入可选列 */
    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
