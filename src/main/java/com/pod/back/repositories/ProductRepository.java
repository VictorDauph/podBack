package com.pod.back.repositories;

import com.pod.back.entities.Product;
import com.pod.back.enums.GenerationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("SELECT p FROM Product p WHERE p.generationStatus = :ready "
            + "AND (p.availableUntil IS NULL OR p.availableUntil > :now)")
    List<Product> findAvailable(@Param("now") LocalDateTime now, @Param("ready") GenerationStatus ready);
}
