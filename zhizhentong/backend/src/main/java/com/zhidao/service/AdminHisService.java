package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.HisCredentialRequest;
import com.zhidao.dto.HisCredentialUpdateRequest;
import com.zhidao.entity.AccessAudit;
import com.zhidao.entity.HisPushBatch;
import com.zhidao.entity.Hospital;
import com.zhidao.entity.HospitalCredential;
import com.zhidao.mapper.AccessAuditMapper;
import com.zhidao.mapper.HisPushBatchMapper;
import com.zhidao.mapper.HospitalCredentialMapper;
import com.zhidao.mapper.HospitalMapper;
import com.zhidao.vo.HisCredentialView;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/**
 * 管理端 · HIS 接入运维：凭据、推送批次、调阅审计。
 *
 * <p>凭据密钥只在创建/轮换时返回一次，列表永不回显；院区管理员只能看
 * 自己绑定院区的数据。
 */
@Service
@RequiredArgsConstructor
public class AdminHisService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final HospitalCredentialMapper credentialMapper;
    private final HisPushBatchMapper pushBatchMapper;
    private final AccessAuditMapper auditMapper;
    private final HospitalMapper hospitalMapper;
    private final AdminScopeService scopeService;

    public List<HisCredentialView> listCredentials() {
        AdminScope scope = scopeService.current();
        LambdaQueryWrapper<HospitalCredential> qw = new LambdaQueryWrapper<HospitalCredential>()
                .orderByDesc(HospitalCredential::getId);
        if (!scope.platform()) {
            qw.in(HospitalCredential::getHospitalCode, scope.hospitalCodes());
        }
        return credentialMapper.selectList(qw).stream().map(this::toView).toList();
    }

    @Transactional
    public CreatedCredential create(HisCredentialRequest req) {
        String hospitalCode = req.hospitalCode().trim();
        AdminScope scope = scopeService.current();
        scope.requireAllowed(hospitalCode);
        Long hospitalExists = hospitalMapper.selectCount(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getHospitalCode, hospitalCode));
        if (hospitalExists == null || hospitalExists == 0) {
            throw new BizException(40001, "院区编码不存在：" + hospitalCode);
        }
        String appKey = StringUtils.hasText(req.appKey()) ? req.appKey().trim() : generateAppKey();
        String appSecret = StringUtils.hasText(req.appSecret()) ? req.appSecret().trim() : generateSecret();
        Long dup = credentialMapper.selectCount(new LambdaQueryWrapper<HospitalCredential>()
                .eq(HospitalCredential::getAppKey, appKey));
        if (dup != null && dup > 0) {
            throw new BizException(40901, "appKey 已存在");
        }
        HospitalCredential c = new HospitalCredential();
        c.setHospitalCode(hospitalCode);
        c.setAppKey(appKey);
        c.setAppSecret(appSecret);
        c.setLabel(StringUtils.hasText(req.label()) ? req.label().trim() : "PROD");
        c.setContact(StringUtils.hasText(req.contact()) ? req.contact().trim() : null);
        c.setEnabled(true);
        try {
            credentialMapper.insert(c);
        } catch (DuplicateKeyException e) {
            throw new BizException(40901, "appKey 已存在");
        }
        return new CreatedCredential(toView(c), appSecret);
    }

    @Transactional
    public HisCredentialView update(long id, HisCredentialUpdateRequest req) {
        HospitalCredential c = requireCredential(id);
        if (req.enabled() != null) c.setEnabled(req.enabled());
        if (req.label() != null) c.setLabel(req.label().trim());
        if (req.contact() != null) c.setContact(req.contact().trim());
        credentialMapper.updateById(c);
        return toView(c);
    }

    @Transactional
    public String rotateSecret(long id) {
        HospitalCredential c = requireCredential(id);
        String secret = generateSecret();
        c.setAppSecret(secret);
        credentialMapper.updateById(c);
        return secret;
    }

    @Transactional
    public void delete(long id) {
        HospitalCredential c = requireCredential(id);
        credentialMapper.deleteById(c.getId());
    }

    public List<HisPushBatch> listPushes(int limit) {
        AdminScope scope = scopeService.current();
        int safeLimit = Math.min(200, Math.max(1, limit));
        LambdaQueryWrapper<HisPushBatch> qw = new LambdaQueryWrapper<HisPushBatch>()
                .orderByDesc(HisPushBatch::getId)
                .last("LIMIT " + safeLimit);
        if (!scope.platform()) {
            qw.in(HisPushBatch::getHospitalCode, scope.hospitalCodes());
        }
        return pushBatchMapper.selectList(qw);
    }

    public List<AccessAudit> listAudits(int limit) {
        AdminScope scope = scopeService.current();
        int safeLimit = Math.min(200, Math.max(1, limit));
        LambdaQueryWrapper<AccessAudit> qw = new LambdaQueryWrapper<AccessAudit>()
                .orderByDesc(AccessAudit::getId)
                .last("LIMIT " + safeLimit);
        if (!scope.platform()) {
            qw.in(AccessAudit::getHospitalCode, scope.hospitalCodes());
        }
        return auditMapper.selectList(qw);
    }

    private HospitalCredential requireCredential(long id) {
        HospitalCredential c = credentialMapper.selectById(id);
        if (c == null) {
            throw new BizException(40401, "凭据不存在");
        }
        scopeService.current().requireAllowed(c.getHospitalCode());
        return c;
    }

    private HisCredentialView toView(HospitalCredential c) {
        return new HisCredentialView(c.getId(), c.getHospitalCode(), c.getAppKey(), c.getLabel(),
                c.getContact(), c.getEnabled(), c.getLastUsedAt(), c.getCreatedAt());
    }

    private static String generateAppKey() {
        byte[] bytes = new byte[6];
        RANDOM.nextBytes(bytes);
        return "hsp-" + HexFormat.of().formatHex(bytes);
    }

    private static String generateSecret() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public record CreatedCredential(HisCredentialView credential, String appSecret) {
    }
}
