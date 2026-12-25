package com.example.ai.order;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ProductMapper {

    @Insert("INSERT INTO product_catalog (product_id, product_name, category, price, stock, enabled, created_at, updated_at) "
            + "VALUES (#{productId}, #{productName}, #{category}, #{price}, #{stock}, #{enabled}, #{createdAt}, #{updatedAt})")
    int insert(Product product);

    @Select("SELECT * FROM product_catalog WHERE product_id = #{productId}")
    Product findById(String productId);

    @Select("SELECT * FROM product_catalog WHERE enabled = TRUE ORDER BY product_id LIMIT #{limit} OFFSET #{offset}")
    List<Product> selectEnabled(@Param("offset") int offset, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM product_catalog WHERE enabled = TRUE")
    long countEnabled();
}
