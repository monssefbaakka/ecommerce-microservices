package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.hr.SyncOutcome;

import java.util.ArrayList;
import java.util.List;

/**
 * What a synchronisation did so far, counted as it goes, written to its SyncLog once it ends. Not thread-safe: one
 * synchronisation runs on one thread.
 */
public class SyncReport {

    private int read;
    private int created;
    private int updated;
    private int unchanged;
    private int terminated;
    private int skipped;
    private final List<Error> errors = new ArrayList<>();

    public void read(int count) {
        read += count;
    }

    public void count(SyncOutcome outcome) {
        switch (outcome) {
            case CREATED -> created++;
            case UPDATED -> updated++;
            case UNCHANGED -> unchanged++;
            case TERMINATED -> terminated++;
            case SKIPPED -> skipped++;
        }
    }

    public void fail(String employeeNumber, String message) {
        errors.add(new Error(employeeNumber, message == null ? "Unknown error" : message));
    }

    public int read() {
        return read;
    }

    public int created() {
        return created;
    }

    public int updated() {
        return updated;
    }

    public int unchanged() {
        return unchanged;
    }

    public int terminated() {
        return terminated;
    }

    public int skipped() {
        return skipped;
    }

    public int failed() {
        return errors.size();
    }

    public List<Error> errors() {
        return List.copyOf(errors);
    }

    public record Error(String employeeNumber, String message) {
    }
}
