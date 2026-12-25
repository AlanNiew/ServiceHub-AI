package com.example.ai.order;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrderItemMapper {

    @Insert("INSERT INTO order_item (order_id, product_id, sku_name, product_name, category, quantity, unit_price, subtotal, created_at) "
            + "VALUES (#{orderId}, #{productId}, #{skuName}, #{productName}, #{category}, #{quantity}, #{unitPrice}, #{subtotal}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OrderItem item);

    @Select("SELECT * FROM order_item WHERE order_id = #{orderId} ORDER BY id ASC")
    List<OrderItem> findByOrderId(Long orderId);
}
