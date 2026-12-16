package com.example.demo.repository;

import com.example.demo.model.Incident;
import com.example.demo.model.IncidentStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    /** Кандидаты для гео-дедупликации: открытые заявки той же категории. */
    List<Incident> findByStatusInAndCategory(Collection<IncidentStatus> statuses, String category);

    // Фильтры для карты (findAll(Sort) приходит из JpaRepository)
    List<Incident> findByStatus(IncidentStatus status, Sort sort);

    List<Incident> findByCategory(String category, Sort sort);

    List<Incident> findByStatusAndCategory(IncidentStatus status, String category, Sort sort);
}
