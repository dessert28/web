package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.Consultation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * Consultation 数据访问。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper} 获得会话单表 CRUD 与条件查询；
 * 本接口的自定义查询用于读取医生资料的姓名与启用状态，供在线咨询校验与
 * 展示。医生资料查询直接写在这里而不是依赖其它模块的实体/Mapper：
 * 在线咨询只需要医生的姓名与启用状态，字段面窄、耦合小。
 */
@Mapper
public interface ConsultationMapper extends BaseMapper<Consultation> {

    /**
     * 校验并读取医生最小信息。
     *
     * <p>手动带上 {@code deleted = 0}，因为这是原生 {@code @Select}，不经过
     * MyBatis-Plus 的逻辑删除注入。
     *
     * @param doctorId doctor.id
     * @return 医生投影；不存在或已逻辑删除时返回 null
     */
    @Select("SELECT id, name, enabled FROM doctor WHERE id = #{doctorId} AND deleted = 0")
    DoctorInfo selectDoctorInfo(@Param("doctorId") long doctorId);

    /**
     * 仅读取医生姓名（列表/详情展示用）。
     *
     * @param doctorId doctor.id
     * @return 医生姓名；不存在时返回 null，由 Service 决定回退文案
     */
    @Select("SELECT name FROM doctor WHERE id = #{doctorId} AND deleted = 0")
    String selectDoctorName(@Param("doctorId") long doctorId);

    /** doctor 表的最小投影，仅映射在线咨询需要的三个字段 */
    class DoctorInfo {
        /** doctor.id */
        private Long id;
        /** 医生姓名 */
        private String name;
        /** 启用标记：1 启用，0 停用（Service 校验 enabled==1） */
        private Integer enabled;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getEnabled() {
            return enabled;
        }

        public void setEnabled(Integer enabled) {
            this.enabled = enabled;
        }
    }
}
