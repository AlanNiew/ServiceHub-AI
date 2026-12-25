package com.example.ai.chat;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ChatSessionMapper {

    @Insert("INSERT INTO chat_session (session_no, user_id, title, context_json, last_message_at, created_at, updated_at) "
            + "VALUES (#{sessionNo}, #{userId}, #{title}, #{contextJson}, #{lastMessageAt}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChatSession session);

    @Select("SELECT * FROM chat_session WHERE id = #{id}")
    ChatSession findById(Long id);

    @Select("SELECT * FROM chat_session WHERE session_no = #{sessionNo}")
    ChatSession findBySessionNo(String sessionNo);

    @Select("SELECT * FROM chat_session WHERE user_id = #{userId} ORDER BY COALESCE(last_message_at, created_at) DESC, id DESC")
    List<ChatSession> findByUserId(Long userId);

    @Select("SELECT * FROM chat_session ORDER BY COALESCE(last_message_at, created_at) DESC, id DESC LIMIT #{limit}")
    List<ChatSession> findRecent(int limit);

    @Update("UPDATE chat_session SET context_json = #{contextJson}, last_message_at = #{lastMessageAt}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateContext(@Param("id") Long id, @Param("contextJson") String contextJson,
                      @Param("lastMessageAt") LocalDateTime lastMessageAt, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE chat_session SET title = #{title}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateTitle(@Param("id") Long id, @Param("title") String title, @Param("updatedAt") LocalDateTime updatedAt);

    @Delete("DELETE FROM chat_session WHERE id = #{id}")
    int deleteById(Long id);

    @Select("SELECT COUNT(*) FROM chat_session WHERE user_id = #{userId}")
    long countByUserId(Long userId);
}
