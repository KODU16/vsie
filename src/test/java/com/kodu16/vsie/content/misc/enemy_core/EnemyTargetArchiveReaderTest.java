package com.kodu16.vsie.content.misc.enemy_core;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Inventory completeness controls whether stale contacts may safely be removed. */
class EnemyTargetArchiveReaderTest {
    @TempDir Path directory;

    @Test void anEmptyExistingInventoryCanConfirmThatOldContactsAreGone() throws Exception {
        var result = EnemyTargetArchiveReader.scan(directory);
        assertTrue(result.complete());
        assertTrue(result.entries().isEmpty());
    }

    @Test void anIncompleteRegionCannotConfirmThatSavedContactsAreGone() throws Exception {
        Files.write(directory.resolve("r.0.0.slvlr"), new byte[8]);
        var result = EnemyTargetArchiveReader.scan(directory);
        assertFalse(result.complete());
    }
}
