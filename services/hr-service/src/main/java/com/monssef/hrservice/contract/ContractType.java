package com.monssef.hrservice.contract;

public enum ContractType {
    PERMANENT(false),     // CDI: no end date when it is signed
    FIXED_TERM(true),     // CDD
    INTERNSHIP(true),     // stage
    APPRENTICESHIP(true); // apprentissage

    private final boolean endDateRequired;

    ContractType(boolean endDateRequired) {
        this.endDateRequired = endDateRequired;
    }

    public boolean isEndDateRequired() {
        return endDateRequired;
    }
}
