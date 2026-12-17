package com.actify.invoice.repository;

import com.actify.invoice.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Looks up categories by code and lists the choices available for invoice routing. */
public interface CategoryRepository extends JpaRepository<Category, String> {

    List<Category> findAllByOrderByCodeAsc();

    List<Category> findAllByActiveTrueOrderByCodeAsc();
}
