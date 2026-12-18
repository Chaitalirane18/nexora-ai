package com.nexora.common;

import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** The authenticated user and the organization the current thread is acting for. */
public final class TenantContext {
    public record Ctx(UUID userId, UUID orgId, String role, Set<String> permissions) {}

    private static final ThreadLocal<Ctx> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(Ctx ctx) { CURRENT.set(ctx); }
    public static void clear() { CURRENT.remove(); }
    public static Ctx get() { return CURRENT.get(); }

    public static Ctx require() {
        Ctx c = CURRENT.get();
        if (c == null) throw ApiException.unauthorized("Authentication required");
        return c;
    }

    public static UUID orgId() { return require().orgId(); }
    public static UUID userId() { return require().userId(); }

    public static <T> T callAs(Ctx ctx, Supplier<T> work) {
        Ctx previous = CURRENT.get();
        CURRENT.set(ctx);
        try {
            return work.get();
        } finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }
}
