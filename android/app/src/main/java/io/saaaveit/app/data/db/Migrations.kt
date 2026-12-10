package io.saaaveit.app.data.db

import androidx.room.migration.Migration

/**
 * Migration registry.
 *
 * There is no released schema before v1, so Room creates both tables from the
 * frozen entities on first open and [MIGRATIONS] is intentionally empty. Every
 * later schema change must:
 *
 *  1. add a `Migration(startVersion, endVersion)` object here with explicit SQL,
 *  2. append it to [MIGRATIONS], and
 *  3. bump [SaaaveitDatabase.VERSION].
 *
 * Destructive migrations (dropping a column/table) need a two-step copy via a
 * temporary table rather than a `DELETE` — history is user data and the 200-entry
 * cap is enforced by the repository, never by a migration.
 *
 * Coordinator follow-up: add `room.schemaLocation` to `app/build.gradle.kts`
 * so `exportSchema = true` writes the v1 schema JSON into version control;
 * Gradle files are owned by workstream G/W0-F, not by data.
 */
val MIGRATIONS: Array<Migration> = emptyArray()
