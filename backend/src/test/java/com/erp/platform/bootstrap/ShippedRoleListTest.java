package com.erp.platform.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** A role added to the permission seed must also be known to {@link TenancyReconciler}. */
class ShippedRoleListTest {

    private static final Path SEED =
            Path.of("src/main/resources/db/migration/R__seed_permissions.sql");
    /** {@code ('<uid>', 'CODE', 'Name', 'Description', true)}: a built-in role row. */
    private static final Pattern ROLE_ROW =
            Pattern.compile("\\('(0{20}[0-9A-Z]{6})',\\s*'[A-Z_]+',.*,\\s*true\\)");

    @Test
    void everyRoleInTheSeed_isKnownAsShipped() throws IOException {
        Set<String> seeded = ROLE_ROW.matcher(Files.readString(SEED, StandardCharsets.UTF_8))
                .results().map(m -> m.group(1)).collect(Collectors.toSet());

        assertThat(seeded).hasSizeGreaterThanOrEqualTo(16);
        assertThat(TenancyReconciler.SEED_ROLE_UIDS).containsAll(seeded);
    }
}
