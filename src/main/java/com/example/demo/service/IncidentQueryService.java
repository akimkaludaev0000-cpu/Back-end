package com.example.demo.service;

import com.example.demo.dto.IncidentDetails;
import com.example.demo.dto.StatsResponse;
import com.example.demo.exception.IncidentNotFoundException;
import com.example.demo.model.Incident;
import com.example.demo.model.IncidentStatus;
import com.example.demo.model.Report;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ReportRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Чтение данных для карты и дашборда. */
@Service
@Transactional(readOnly = true)
public class IncidentQueryService {

    private final IncidentRepository incidents;
    private final ReportRepository reports;

    public IncidentQueryService(IncidentRepository incidents, ReportRepository reports) {
        this.incidents = incidents;
        this.reports = reports;
    }

    /** Список заявок, новые сверху. Оба фильтра необязательны. */
    public List<Incident> list(String statusParam, String categoryParam) {
        IncidentStatus status = parseStatus(statusParam);
        String category = (categoryParam == null || categoryParam.isBlank())
                ? null : categoryParam.trim().toLowerCase();
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt");

        if (status != null && category != null) return incidents.findByStatusAndCategory(status, category, newestFirst);
        if (status != null) return incidents.findByStatus(status, newestFirst);
        if (category != null) return incidents.findByCategory(category, newestFirst);
        return incidents.findAll(newestFirst);
    }

    /**
     * Статистика считается в памяти: для хакатона (сотни заявок) это быстрее написать и проще отладить,
     * чем 4 SQL-запроса с GROUP BY. На десятках тысяч заявок перейти на GROUP BY в репозитории.
     */
    public StatsResponse stats() {
        List<Incident> all = incidents.findAll();

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (IncidentStatus s : IncidentStatus.values()) {
            byStatus.put(s.name(), 0L);
        }
        all.forEach(i -> byStatus.merge(i.getStatus().name(), 1L, Long::sum));

        Map<String, Long> byCategory = all.stream()
                .collect(Collectors.groupingBy(Incident::getCategory, TreeMap::new, Collectors.counting()));

        long rejected = all.stream().mapToLong(Incident::getRejectedAttempts).sum();
        long confirmations = all.stream().mapToLong(Incident::getConfirmationsCount).sum();

        return new StatsResponse(all.size(), byStatus, byCategory, rejected, confirmations);
    }

    /** Одна заявка + история обращений жителей по ней. */
    public IncidentDetails details(Long id) {
        Incident incident = incidents.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
        List<IncidentDetails.ReportView> history = reports.findByIncidentId(id).stream()
                .sorted(Comparator.comparing(Report::getCreatedAt))
                .map(r -> new IncidentDetails.ReportView(r.getId(), r.getCreatedAt(), r.getComment(), r.getPhotoUrl()))
                .toList();
        return new IncidentDetails(incident, history);
    }

    private static IncidentStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return IncidentStatus.valueOf(raw.trim().toUpperCase());   // ?status=open тоже работает
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Неизвестный статус '" + raw + "'. Допустимые: "
                    + Arrays.toString(IncidentStatus.values()));
        }
    }
}
