package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class BatchBoundaryTest {
    @Test
    void failedNestedGroupsRestoreTheBatchAndKeepOuterCheckpoint() {
        var editor = USchemaEditor.create("S").begin();
        editor.addEntity("Outer");
        var failure = new IllegalArgumentException();
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> editor.batch(e -> {
            e.addEntity("Leak");
            e.begin().begin();
            throw failure;
        })));
        assertTrue(editor.findEntity("Leak").isEmpty());
        assertTrue(editor.findEntity("Outer").isPresent());
        editor.rollback();
        assertTrue(editor.entities().isEmpty());
        assertFalse(editor.inBatch());
    }

    @Test
    void callbacksCannotCloseBatchOrLeaveOpenGroups() {
        var editor = USchemaEditor.create("S");
        assertThrows(IllegalStateException.class, () -> editor.batch(USchemaEditor::commit));
        assertThrows(IllegalStateException.class, () -> editor.batch(USchemaEditor::rollback));
        assertThrows(IllegalStateException.class, () -> editor.batch(USchemaEditor::begin));
        assertFalse(editor.inBatch());
        editor.batch(e -> {
            e.begin().commit();
            e.batch(inner -> inner.addEntity("A"));
            assertThrows(IllegalStateException.class, e::commit);
        });
        assertTrue(editor.findEntity("A").isPresent());
        assertFalse(editor.inBatch());
    }
}
