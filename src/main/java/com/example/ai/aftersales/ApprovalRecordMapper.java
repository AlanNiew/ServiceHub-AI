package com.example.ai.aftersales;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalRecordMapper {

    @Insert("INSERT INTO approval_record (application_id, action, operator_id, operator_name, operator_role, remark, created_at) "
            + "VALUES (#{applicationId}, #{action}, #{operatorId}, #{operatorName}, #{operatorRole}, #{remark}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ApprovalRecord record);

    @Select("SELECT * FROM approval_record WHERE application_id = #{applicationId} ORDER BY id ASC")
    List<ApprovalRecord> findByApplicationId(Long applicationId);

    @Select("SELECT COUNT(*) FROM approval_record WHERE application_id = #{applicationId}")
    long countByApplicationId(Long applicationId);
}
