package com.example.taskmanager.repository;

import com.example.taskmanager.entity.Grievance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GrievanceRepository extends JpaRepository<Grievance, Long> {
    List<Grievance> findAllByOrderByCreatedAtDesc();
    List<Grievance> findByUserEmailIgnoreCaseOrderByCreatedAtDesc(String userEmail);
    long deleteByUserEmailIgnoreCase(String userEmail);
}
