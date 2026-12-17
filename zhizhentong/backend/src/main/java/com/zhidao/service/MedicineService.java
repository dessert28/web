package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.MedicineRequest;
import com.zhidao.entity.Medicine;
import com.zhidao.mapper.MedicineMapper;
import com.zhidao.vo.MedicineView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;

/**
 * 管理端 · 药品数据服务。
 *
 * <p>权限边界：上层接口位于 {@code /api/admin/medicines}，由 SecurityConfig 统一要求 ADMIN。
 *
 * <p>列表返回全部状态（包括已停用），由管理员决定是否继续维护；
 * 删除走逻辑删除，统计口径随 MyBatis-Plus 逻辑删除插件自动排除已删除记录。
 * 业务异常码：40000 参数校验失败（名称空/负数）、40400 药品不存在。
 *
 * <p>写操作均标注 {@code @Transactional}，校验异常会触发回滚；查询不加事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineService {

    private static final long MAX_PAGE_SIZE = 100;

    private final MedicineMapper medicineMapper;

    /**
     * 分页查询药品列表（包含启用与停用全部状态，不按 enabled 过滤）。
     *
     * <p>筛选条件：hospitalCode 精确匹配院区（空白忽略）、category 精确匹配分类（空白忽略）、
     * keyword 对药品名称做模糊匹配。结果按 id 倒序，新建药品排在最前。
     * page/size 会被收敛到合法范围（page 最小 1，size 限制在 1-100）。
     *
     * @param hospitalCode 院区编码，可为 null/空白
     * @param category     分类，可为 null/空白
     * @param keyword      药品名称关键词，可为 null/空白
     * @param page         页码，从 1 开始
     * @param size         每页条数，最大 100
     * @return 分页后的药品视图
     */
    public PageResult<MedicineView> page(String hospitalCode, String category,
                                         String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<Medicine> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(Medicine::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(category)) {
            qw.eq(Medicine::getCategory, category.trim());
        }
        if (StringUtils.hasText(keyword)) {
            qw.like(Medicine::getName, keyword.trim());
        }
        qw.orderByDesc(Medicine::getId);

        Page<Medicine> result = medicineMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<MedicineView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 新建药品。
     *
     * <p>名称必填且最长 128 位；stock/price/usageCount 必须非负（Service 兜底校验，
     * 失败抛 40000）。未传的数值字段缺省为 0，enabled 缺省为 true；
     * 院区/分类/规格空白串归一为 null。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param req 药品创建请求
     * @return 新药品主键 id
     */
    @Transactional
    public Long create(MedicineRequest req) {
        Medicine medicine = new Medicine();
        medicine.setHospitalCode(trimToNull(req.hospitalCode()));
        medicine.setName(requireName(req.name()));
        medicine.setCategory(trimToNull(req.category()));
        medicine.setSpec(trimToNull(req.spec()));
        medicine.setStock(nonNegative(req.stock(), 0, "库存"));
        medicine.setPrice(nonNegative(req.price(), BigDecimal.ZERO, "价格"));
        medicine.setUsageCount(nonNegative(req.usageCount(), 0, "使用次数"));
        medicine.setEnabled(req.enabled() == null ? Boolean.TRUE : req.enabled());
        medicineMapper.insert(medicine);
        return medicine.getId();
    }

    /**
     * 更新药品。
     *
     * <p>药品不存在抛 40400。名称必填并重新校验；stock/price/usageCount 若非 null
     * 则校验非负并覆盖，为 null 时保留数据库原值（避免局部更新把统计字段清零）；
     * enabled 为 null 时同样保留原状态。院区/分类/规格按请求值覆盖，空白归一为 null。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id  药品主键
     * @param req 药品更新请求
     */
    @Transactional
    public void update(long id, MedicineRequest req) {
        Medicine medicine = requireMedicine(id);
        medicine.setHospitalCode(trimToNull(req.hospitalCode()));
        medicine.setName(requireName(req.name()));
        medicine.setCategory(trimToNull(req.category()));
        medicine.setSpec(trimToNull(req.spec()));
        if (req.stock() != null) {
            medicine.setStock(nonNegative(req.stock(), 0, "库存"));
        }
        if (req.price() != null) {
            medicine.setPrice(nonNegative(req.price(), BigDecimal.ZERO, "价格"));
        }
        if (req.usageCount() != null) {
            medicine.setUsageCount(nonNegative(req.usageCount(), 0, "使用次数"));
        }
        if (req.enabled() != null) {
            medicine.setEnabled(req.enabled());
        }
        medicineMapper.updateById(medicine);
    }

    /**
     * 逻辑删除药品。
     *
     * <p>药品不存在抛 40400；删除由 MyBatis-Plus 逻辑删除插件把 deleted 置 1，
     * 不是物理删除，之后分页与药品统计均自动排除该记录。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id 药品主键
     */
    @Transactional
    public void delete(long id) {
        requireMedicine(id);
        medicineMapper.deleteById(id);
    }

    /* ============================ 内部 ============================ */

    private Medicine requireMedicine(long id) {
        Medicine medicine = medicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException(40400, "药品不存在");
        }
        return medicine;
    }

    private String requireName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "药品名称不能为空");
        }
        if (name.length() > 128) {
            throw new BizException(40000, "药品名称最长 128 位");
        }
        return name;
    }

    private Integer nonNegative(Integer value, int defaultValue, String label) {
        if (value == null) {
            return defaultValue;
        }
        if (value < 0) {
            throw new BizException(40000, label + "不能为负数");
        }
        return value;
    }

    private BigDecimal nonNegative(BigDecimal value, BigDecimal defaultValue, String label) {
        if (value == null) {
            return defaultValue;
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException(40000, label + "不能为负数");
        }
        return value;
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private MedicineView toView(Medicine m) {
        return new MedicineView(m.getId(), m.getHospitalCode(), m.getName(), m.getCategory(),
                m.getSpec(), m.getStock(), m.getPrice(), m.getUsageCount(), m.getEnabled(),
                m.getCreatedAt(), m.getUpdatedAt());
    }
}
