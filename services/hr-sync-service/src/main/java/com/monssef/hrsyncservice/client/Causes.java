package com.monssef.hrsyncservice.client;

// Looks through the causes of a failure: Feign and RestClient wrap the IOException of a failed call in their own
public final class Causes {

    private Causes() {
    }

    // true if the failure itself or one of its causes is one of the given types
    @SafeVarargs
    public static boolean contain(Throwable failure, Class<? extends Throwable>... types) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            for (Class<? extends Throwable> type : types) {
                if (type.isInstance(current)) {
                    return true;
                }
            }
        }
        return false;
    }
}
