package com.monssef.productservice.product;

import com.monssef.productservice.product.dto.ProductDTO;
import com.monssef.productservice.product.dto.ProductRequest;
import com.monssef.productservice.product.dto.ProductUpdateRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// The category is left to ProductService: it loads it from categoryId (400 or 404 if invalid)
@Mapper(componentModel = "spring")
public interface ProductMapper {

    @Mapping(target = "categoryId", source = "category.id")
    ProductDTO toDto(Product product);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    Product toEntity(ProductRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "stock", ignore = true) // ProductService.adjustStock
    void update(ProductUpdateRequest request, @MappingTarget Product product);
}
