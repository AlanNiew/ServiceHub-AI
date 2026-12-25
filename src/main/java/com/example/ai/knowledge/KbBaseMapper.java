package com.example.ai.knowledge;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KbBaseMapper {

    @Insert("INSERT INTO kb_base (name, description, enabled, created_at) VALUES (#{name}, #{description}, #{enabled}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(KbBase base);

    @Select("SELECT * FROM kb_base WHERE id = #{id}")
    KbBase findById(Long id);

    @Select("SELECT * FROM kb_base WHERE name = #{name}")
    KbBase findByName(String name);

    @Select("SELECT COUNT(*) FROM kb_base")
    long count();

    @Select("SELECT * FROM kb_base ORDER BY id ASC")
    List<KbBase> findAll();
}
