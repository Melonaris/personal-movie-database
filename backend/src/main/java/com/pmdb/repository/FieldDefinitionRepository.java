package com.pmdb.repository;

import com.pmdb.model.entity.FieldDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FieldDefinitionRepository extends JpaRepository<FieldDefinition, String> {
}
