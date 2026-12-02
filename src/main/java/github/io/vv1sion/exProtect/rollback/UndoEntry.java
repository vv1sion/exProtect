package github.io.vv1sion.exProtect.rollback;

import java.util.List;

record UndoEntry(List<Long> ids, boolean rollback) {
}
