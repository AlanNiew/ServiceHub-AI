package com.example.ai.auth;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {

    @Select("SELECT * FROM app_user WHERE username = #{username}")
    UserAccount findByUsername(String username);

    @Select("SELECT * FROM app_user WHERE id = #{id}")
    UserAccount findById(Long id);

    @Insert("INSERT INTO app_user (username, password_hash, display_name, phone, email, role, enabled, created_at, updated_at) "
            + "VALUES (#{username}, #{passwordHash}, #{displayName}, #{phone}, #{email}, #{role}, #{enabled}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserAccount user);

    @Select("SELECT COUNT(*) FROM app_user")
    long count();
}
