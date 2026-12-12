package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.sync.EmployeeMapper.MappedEmployee;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The order the employees are sent to hr-service in: a manager before the people who report to them. hr-service only
 * accepts a manager it already knows, so a team sent before its manager would fail on the first import and only go
 * through on the next one.
 * First those whose manager is not in the list (the top of the organization, or a manager already in hr-service),
 * then their reports, level by level. A loop of managers in SAP comes last, in the order of SAP: hr-service refuses it.
 */
final class ManagersFirst {

    private ManagersFirst() {
    }

    static List<MappedEmployee> order(List<MappedEmployee> employees) {
        Set<String> numbers = new HashSet<>();
        Map<String, List<Integer>> reportsByManager = new HashMap<>();
        for (int i = 0; i < employees.size(); i++) {
            numbers.add(employees.get(i).employeeNumber());
            String manager = employees.get(i).request().managerNumber();
            if (manager != null) {
                reportsByManager.computeIfAbsent(manager, m -> new ArrayList<>()).add(i);
            }
        }
        Deque<Integer> next = new ArrayDeque<>();
        for (int i = 0; i < employees.size(); i++) {
            String manager = employees.get(i).request().managerNumber();
            if (manager == null || !numbers.contains(manager)) {
                next.add(i);
            }
        }
        List<MappedEmployee> ordered = new ArrayList<>(employees.size());
        boolean[] placed = new boolean[employees.size()];
        while (!next.isEmpty()) {
            int i = next.poll();
            if (placed[i]) {
                continue;
            }
            placed[i] = true;
            ordered.add(employees.get(i));
            reportsByManager.getOrDefault(employees.get(i).employeeNumber(), List.of()).forEach(next::add);
        }
        for (int i = 0; i < employees.size(); i++) {
            if (!placed[i]) {
                ordered.add(employees.get(i));
            }
        }
        return ordered;
    }
}
