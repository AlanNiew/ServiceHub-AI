package com.example.ai.knowledge;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KbChunkMapper {

    @Insert("INSERT INTO kb_chunk (document_id, chunk_index, section, content, char_count, vector_id, created_at) "
            + "VALUES (#{documentId}, #{chunkIndex}, #{section}, #{content}, #{charCount}, #{vectorId}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(KbChunk chunk);

    @Select("SELECT * FROM kb_chunk WHERE document_id = #{documentId} ORDER BY chunk_index ASC")
    List<KbChunk> findByDocumentId(Long documentId);

    @Select("SELECT * FROM kb_chunk WHERE vector_id = #{vectorId}")
    KbChunk findByVectorId(String vectorId);

    @Delete("DELETE FROM kb_chunk WHERE document_id = #{documentId}")
    int deleteByDocumentId(Long documentId);

    @Select("SELECT COUNT(*) FROM kb_chunk")
    long countAll();

    @Select("SELECT COUNT(*) FROM kb_chunk WHERE document_id = #{documentId}")
    long countByDocumentId(Long documentId);
}
