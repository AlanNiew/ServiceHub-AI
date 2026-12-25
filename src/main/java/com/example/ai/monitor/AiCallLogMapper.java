package com.example.ai.monitor;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AiCallLogMapper {

    @Insert("INSERT INTO ai_call_log (trace_id, user_id, scene, provider, model, prompt_version, prompt_tokens, completion_tokens, "
            + "total_tokens, duration_ms, status, error_message, created_at) VALUES (#{traceId}, #{userId}, #{scene}, #{provider}, "
            + "#{model}, #{promptVersion}, #{promptTokens}, #{completionTokens}, #{totalTokens}, #{durationMs}, #{status}, "
            + "#{errorMessage}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiCallLog log);

    @Select("SELECT * FROM ai_call_log ORDER BY id DESC LIMIT #{limit}")
    List<AiCallLog> findRecent(int limit);

    @Select("SELECT COUNT(*) FROM ai_call_log")
    long count();

    @Select("SELECT COALESCE(SUM(total_tokens), 0) FROM ai_call_log")
    long sumTokens();
}
