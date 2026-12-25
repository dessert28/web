package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DepartmentRequest;
import com.zhidao.entity.Department;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.Hospital;
import com.zhidao.mapper.DepartmentMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.HospitalMapper;
import com.zhidao.vo.AdminDepartmentView;
import com.zhidao.vo.DirectoryDepartmentView;
import com.zhidao.vo.DirectoryHospitalView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 科室与公开院区目录业务。
 *
 * <p>职责分两块：
 * <ul>
 *   <li><b>公开目录</b>：院区统计与启用科室列表，供未登录用户浏览；
 *       只暴露启用的科室/医生，且只统计启用数据。</li>
 *   <li><b>管理端维护</b>：科室分页与增改删（逻辑删除）。管理端接口本身
 *       由 SecurityConfig 的 {@code /api/admin/** -> ADMIN} 保护；本类负责
 *       院区存在性、同院区重名校验（40900）与 40400 处理。</li>
 * </ul>
 *
 * <p>跨表关联不使用数据库外键：院区统计与名称拼装在内存中通过小表映射补齐。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private static final long MAX_PAGE_SIZE = 100;

    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;
    private final HospitalMapper hospitalMapper;
    private final AdminScopeService scopeService;

    /* ============================ 公开目录 ============================ */

    /**
     * 院区目录：院区基础信息 + 启用的科室数 / 医生数。
     *
     * <p>公开接口，不要求登录。只统计 {@code enabled=1} 且未逻辑删除的
     * 科室与医生；院区按 id 升序返回，无数据返回空列表。
     *
     * @return 院区目录视图列表
     */
    public List<DirectoryHospitalView> listHospitals() {
        // 院区本身不按启用状态过滤，只保证未逻辑删除（MyBatis-Plus 自动过滤 deleted）
        List<Hospital> hospitals = hospitalMapper.selectList(new LambdaQueryWrapper<Hospital>()
                .orderByAsc(Hospital::getId));
        if (hospitals.isEmpty()) return List.of();

        // 一次取出启用的科室/医生后按院区编码分组计数，避免逐院区 count 造成 N+1
        List<Department> departments = departmentMapper.selectList(new LambdaQueryWrapper<Department>()
                .eq(Department::getEnabled, true));
        List<Doctor> doctors = doctorMapper.selectList(new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getEnabled, true));

        Map<String, Long> deptCounts = departments.stream()
                .collect(Collectors.groupingBy(Department::getHospitalCode, Collectors.counting()));
        Map<String, Long> doctorCounts = doctors.stream()
                .collect(Collectors.groupingBy(Doctor::getHospitalCode, Collectors.counting()));

        return hospitals.stream()
                .map(h -> new DirectoryHospitalView(
                        h.getHospitalCode(),
                        h.getName(),
                        h.getLevel(),
                        h.getCity(),
                        deptCounts.getOrDefault(h.getHospitalCode(), 0L),
                        doctorCounts.getOrDefault(h.getHospitalCode(), 0L)))
                .toList();
    }

    /**
     * 公开科室列表：只返回启用的科室，按院区排序字段与 id 排序。
     *
     * <p>公开接口，不要求登录。可选按院区编码精确过滤、按科室名称模糊过滤；
     * doctorCount 只统计该科室启用的医生。科室不存在时返回空列表，不抛异常。
     *
     * @param hospitalCode 可选院区编码
     * @param keyword      可选科室名称关键词
     * @return 科室目录视图列表
     */
    public List<DirectoryDepartmentView> listPublicDepartments(String hospitalCode, String keyword) {
        LambdaQueryWrapper<Department> qw = new LambdaQueryWrapper<Department>()
                .eq(Department::getEnabled, true);
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(Department::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(keyword)) {
            qw.like(Department::getName, keyword.trim());
        }
        qw.orderByAsc(Department::getSortOrder).orderByAsc(Department::getId);

        List<Department> departments = departmentMapper.selectList(qw);
        if (departments.isEmpty()) return List.of();

        Map<String, String> hospitalNames = hospitalNames();
        return departments.stream()
                .map(d -> new DirectoryDepartmentView(
                        d.getId(),
                        d.getHospitalCode(),
                        hospitalNames.getOrDefault(d.getHospitalCode(), d.getHospitalCode()),
                        d.getName(),
                        d.getDescription(),
                        d.getLocation(),
                        // 每个科室单独 count：科室数量级为几十，简单优先，不引入 group by 复杂度
                        countEnabledDoctors(d.getId()),
                        d.getEnabled()))
                .toList();
    }

    /* ============================ 管理端 ============================ */

    /**
     * 管理端分页查询科室。
     *
     * <p>仅由 ADMIN 端点调用，包含启用与停用科室；可选按院区编码、名称关键词过滤。
     * 排序固定为 hospitalCode、sortOrder、id 升序；page/size 做安全裁剪
     * （page 最小 1、size 范围 1~100），避免前端一次拉全表。
     *
     * @param hospitalCode 可选院区编码
     * @param keyword      可选科室名称关键词
     * @param page         页码，从 1 开始
     * @param size         每页条数
     * @return 分页科室视图（含院区名称）
     */
    public PageResult<AdminDepartmentView> page(String hospitalCode, String keyword, long page, long size) {
        // 防御前端传入过大的 size 或非法页码；不改变接口契约
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        Set<String> codes = scopeService.current().effectiveFilter(hospitalCode);
        LambdaQueryWrapper<Department> qw = new LambdaQueryWrapper<Department>()
                .in(codes != null, Department::getHospitalCode, codes);
        if (StringUtils.hasText(keyword)) {
            qw.like(Department::getName, keyword.trim());
        }
        // 与公开目录保持一致的排序：先院区，再科室顺序，最后 id 兜底
        qw.orderByAsc(Department::getHospitalCode)
                .orderByAsc(Department::getSortOrder)
                .orderByAsc(Department::getId);

        Page<Department> result = departmentMapper.selectPage(new Page<>(safePage, safeSize), qw);
        Map<String, String> hospitalNames = hospitalNames();
        List<AdminDepartmentView> records = result.getRecords().stream()
                .map(d -> new AdminDepartmentView(
                        d.getId(),
                        d.getHospitalCode(),
                        hospitalNames.getOrDefault(d.getHospitalCode(), d.getHospitalCode()),
                        d.getName(),
                        d.getDescription(),
                        d.getLocation(),
                        d.getSortOrder(),
                        d.getEnabled()))
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 新建科室。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。关键校验：
     * <ul>
     *   <li>院区编码非空且院区存在，否则抛 40000</li>
     *   <li>科室名称去空白后非空，否则抛 40000</li>
     *   <li>同院区未删除记录中不能重名，否则抛 40900</li>
     * </ul>
     * sortOrder 缺省 0，enabled 缺省 true。
     *
     * @param req 科室创建请求
     * @return 新科室 id
     */
    @Transactional
    public Long create(DepartmentRequest req) {
        String hospitalCode = requireHospital(req.hospitalCode());
        scopeService.current().requireAllowed(hospitalCode);
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "科室名称不能为空");
        }
        ensureNameAvailable(hospitalCode, name, null);

        Department d = new Department();
        d.setHospitalCode(hospitalCode);
        d.setName(name);
        d.setDescription(req.description());
        d.setLocation(req.location());
        // 新建时缺省值：排序 0、启用；更新时 null 表示保留原值
        d.setSortOrder(req.sortOrder() == null ? 0 : req.sortOrder());
        d.setEnabled(req.enabled() != null ? req.enabled() : true);
        departmentMapper.insert(d);
        log.info("管理端新建科室 id={} hospital={} name={}", d.getId(), hospitalCode, name);
        return d.getId();
    }

    /**
     * 更新科室。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。关键校验：科室不存在抛 40400；
     * 目标院区存在性、名称非空、同院区重名校验与新建相同（40000/40900）。
     * 更新排重时排除自身 id；sortOrder/enabled 为 null 时保留原值。
     *
     * @param id  科室 id
     * @param req 科室更新请求
     * @throws BizException 40400 科室不存在；40000 院区/名称非法；40900 同院区重名
     */
    @Transactional
    public void update(long id, DepartmentRequest req) {
        Department d = departmentMapper.selectById(id);
        if (d == null) {
            throw new BizException(40400, "科室不存在");
        }
        String hospitalCode = requireHospital(req.hospitalCode());
        AdminScope scope = scopeService.current();
        scope.requireAllowed(d.getHospitalCode());
        scope.requireAllowed(hospitalCode);
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "科室名称不能为空");
        }
        ensureNameAvailable(hospitalCode, name, id);

        d.setHospitalCode(hospitalCode);
        d.setName(name);
        d.setDescription(req.description());
        d.setLocation(req.location());
        // null 表示保持原值：避免前端局部更新时把排序/启用状态意外清空
        if (req.sortOrder() != null) {
            d.setSortOrder(req.sortOrder());
        }
        if (req.enabled() != null) {
            d.setEnabled(req.enabled());
        }
        departmentMapper.updateById(d);
        log.info("管理端更新科室 id={} hospital={} name={}", id, hospitalCode, name);
    }

    /**
     * 逻辑删除科室。
     *
     * <p>事务方法，仅由 ADMIN 端点调用。科室不存在抛 40400；
     * 通过 MyBatis-Plus {@code @TableLogic} 将 deleted 置 1，不物理删除、
     * 也不级联删除该科室下的医生资料（历史医生数据保留，由运营自行处理）。
     *
     * @param id 科室 id
     * @throws BizException 40400 科室不存在
     */
    @Transactional
    public void delete(long id) {
        Department d = departmentMapper.selectById(id);
        if (d == null) {
            throw new BizException(40400, "科室不存在");
        }
        scopeService.current().requireAllowed(d.getHospitalCode());
        departmentMapper.deleteById(id);
        log.info("管理端删除科室 id={}", id);
    }

    /* ============================ 内部辅助 ============================ */

    /** 统计某科室启用的未删除医生数；逻辑删除条件由 MyBatis-Plus 自动拼接 */
    private long countEnabledDoctors(long departmentId) {
        Long n = doctorMapper.selectCount(new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getDepartmentId, departmentId)
                .eq(Doctor::getEnabled, true));
        return n == null ? 0L : n;
    }

    /** 一次查出全部院区编码 → 展示名映射（不存在时用编码兜底），避免逐行查询 */
    private Map<String, String> hospitalNames() {
        return hospitalMapper.selectList(new LambdaQueryWrapper<Hospital>()).stream()
                .collect(Collectors.toMap(
                        Hospital::getHospitalCode,
                        h -> h.getName() == null ? h.getHospitalCode() : h.getName(),
                        (a, b) -> a));
    }

    /**
     * 校验并返回规范化后的院区编码。
     * 编码为空或院区不存在均抛 40000（请求参数/业务前置条件不合法）。
     */
    private String requireHospital(String code) {
        String trimmed = code == null ? "" : code.trim();
        if (trimmed.isEmpty()) {
            throw new BizException(40000, "院区编码不能为空");
        }
        Hospital hospital = hospitalMapper.selectOne(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getHospitalCode, trimmed));
        if (hospital == null) {
            throw new BizException(40000, "院区不存在");
        }
        return trimmed;
    }

    /**
     * 校验同院区未删除记录内科室名唯一；更新时通过 excludeId 排除自身。
     * 重复抛 40900（状态冲突）。
     */
    private void ensureNameAvailable(String hospitalCode, String name, Long excludeId) {
        LambdaQueryWrapper<Department> qw = new LambdaQueryWrapper<Department>()
                .eq(Department::getHospitalCode, hospitalCode)
                .eq(Department::getName, name);
        if (excludeId != null) {
            qw.ne(Department::getId, excludeId);
        }
        Long exists = departmentMapper.selectCount(qw);
        if (exists != null && exists > 0) {
            throw new BizException(40900, "该院区已存在同名科室");
        }
    }
}
