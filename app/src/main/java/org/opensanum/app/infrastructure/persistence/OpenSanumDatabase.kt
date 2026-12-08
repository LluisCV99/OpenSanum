package org.opensanum.app.infrastructure.persistence

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import org.json.JSONObject

internal class OpenSanumDatabase(private val context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE app_metadata (
                key TEXT PRIMARY KEY NOT NULL,
                value TEXT NOT NULL
            )""",
        )
        db.execSQL("INSERT INTO app_metadata (key, value) VALUES ('local_revision', '1')")

        db.execSQL(
            """CREATE TABLE conversations (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                memory_enabled INTEGER NOT NULL DEFAULT 1,
                active_leaf_id TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE messages (
                id TEXT PRIMARY KEY NOT NULL,
                conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
                parent_message_id TEXT,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                status TEXT NOT NULL,
                risk_level TEXT NOT NULL,
                citations_json TEXT NOT NULL DEFAULT '[]',
                tool_traces_json TEXT NOT NULL DEFAULT '[]',
                attachments_json TEXT NOT NULL DEFAULT '[]',
                created_at INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX idx_messages_conv_created ON messages(conversation_id, created_at)")

        db.execSQL(
            """CREATE TABLE generation_attempts (
                id TEXT PRIMARY KEY NOT NULL,
                conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
                assistant_message_id TEXT NOT NULL,
                triggering_message_id TEXT NOT NULL,
                status TEXT NOT NULL,
                last_sequence INTEGER NOT NULL,
                backend TEXT,
                ttft_ms INTEGER,
                decode_tps REAL,
                error_code TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE documents (
                id TEXT PRIMARY KEY NOT NULL,
                display_name TEXT NOT NULL,
                mime TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                page_count INTEGER NOT NULL DEFAULT 0,
                ocr_status TEXT NOT NULL DEFAULT 'PENDING',
                tags_json TEXT NOT NULL DEFAULT '[]',
                created_at INTEGER NOT NULL,
                clinical_title TEXT,
                document_type TEXT NOT NULL DEFAULT 'OTHER',
                study_date INTEGER,
                ai_summary TEXT,
                ai_summary_updated_at INTEGER,
                classification_status TEXT NOT NULL DEFAULT 'UNCLASSIFIED',
                classification_confidence REAL,
                classification_source TEXT NOT NULL DEFAULT 'MANUAL',
                user_locked_fields_json TEXT NOT NULL DEFAULT '[]'
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_documents_study_date ON documents(study_date DESC)")

        db.execSQL(
            """CREATE TABLE document_pages (
                document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
                page_number INTEGER NOT NULL,
                extracted_text TEXT NOT NULL,
                extractor_version TEXT NOT NULL,
                PRIMARY KEY (document_id, page_number)
            )""",
        )

        db.execSQL(
            "CREATE VIRTUAL TABLE document_pages_fts USING fts4(document_id, page_number, body, tokenize=unicode61)",
        )

        db.execSQL(
            """CREATE TABLE evidence_spans (
                id TEXT PRIMARY KEY NOT NULL,
                document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
                document_name TEXT NOT NULL,
                page_number INTEGER NOT NULL,
                start_offset INTEGER NOT NULL,
                end_offset INTEGER NOT NULL,
                excerpt TEXT NOT NULL,
                source_sha256 TEXT NOT NULL,
                extractor_version TEXT NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX idx_evidence_doc ON evidence_spans(document_id)")

        db.execSQL(
            """CREATE TABLE health_observations (
                id TEXT PRIMARY KEY NOT NULL,
                code TEXT NOT NULL,
                label TEXT NOT NULL,
                raw_value TEXT NOT NULL,
                numeric_value TEXT,
                unit TEXT NOT NULL DEFAULT '',
                reference_range TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL,
                verification_status TEXT NOT NULL,
                evidence_id TEXT,
                observed_at INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX idx_obs_label_time ON health_observations(label, observed_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_obs_time ON health_observations(observed_at DESC, id DESC)")

        db.execSQL(
            """CREATE TABLE medications (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                dosage TEXT NOT NULL,
                schedule TEXT NOT NULL,
                source TEXT NOT NULL,
                status TEXT NOT NULL,
                user_confirmed INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE memory_items (
                id TEXT PRIMARY KEY NOT NULL,
                category TEXT NOT NULL,
                content TEXT NOT NULL,
                source TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE consent_records (
                purpose TEXT PRIMARY KEY NOT NULL,
                granted INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE pending_proposals (
                id TEXT PRIMARY KEY NOT NULL,
                principal_label TEXT NOT NULL,
                kind TEXT NOT NULL,
                title TEXT NOT NULL,
                summary TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                payload_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                status TEXT NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE access_audit (
                id TEXT PRIMARY KEY NOT NULL,
                timestamp INTEGER NOT NULL,
                principal_label TEXT NOT NULL,
                action TEXT NOT NULL,
                required_scope TEXT NOT NULL,
                outcome TEXT NOT NULL,
                resource_count INTEGER NOT NULL DEFAULT 0
            )""",
        )

        createProfileAndSymptomTables(db)
        createAnatomyAndEpisodeTables(db)
    }

    private fun createProfileAndSymptomTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS health_profile (
                id TEXT PRIMARY KEY NOT NULL,
                sex TEXT NOT NULL DEFAULT 'UNSPECIFIED',
                age_years INTEGER,
                height_cm REAL,
                weight_kg REAL,
                waist_cm REAL,
                neck_cm REAL,
                hip_cm REAL,
                wrist_cm REAL,
                forearm_cm REAL,
                skinfold_chest_mm REAL,
                skinfold_abdomen_mm REAL,
                skinfold_thigh_mm REAL,
                skinfold_triceps_mm REAL,
                skinfold_suprailiac_mm REAL,
                skinfold_midaxillary_mm REAL,
                skinfold_subscapular_mm REAL,
                ref_body_fat_pct REAL,
                ref_body_fat_source TEXT NOT NULL DEFAULT '',
                ref_baseline_est_pct REAL,
                preferred_bf_method TEXT NOT NULL DEFAULT 'AUTO',
                blood_type TEXT NOT NULL DEFAULT '',
                allergies_summary TEXT NOT NULL DEFAULT '',
                conditions_summary TEXT NOT NULL DEFAULT '',
                surgeries_history TEXT NOT NULL DEFAULT '',
                family_history TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL DEFAULT 0
            )""",
        )

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS body_symptoms (
                region TEXT PRIMARY KEY NOT NULL,
                severity INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL
            )""",
        )

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS body_composition_history (
                id TEXT PRIMARY KEY NOT NULL,
                recorded_at INTEGER NOT NULL,
                weight_kg REAL,
                waist_cm REAL,
                neck_cm REAL,
                hip_cm REAL,
                wrist_cm REAL,
                forearm_cm REAL,
                body_fat_pct REAL,
                body_fat_method TEXT NOT NULL DEFAULT '',
                lean_mass_kg REAL,
                fat_mass_kg REAL,
                ffmi REAL,
                source TEXT NOT NULL DEFAULT 'profile'
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_body_comp_history_time ON body_composition_history(recorded_at DESC)")
    }

    private fun createAnatomyAndEpisodeTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS clinical_episodes (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                pathology_label TEXT NOT NULL DEFAULT '',
                condition_kind TEXT NOT NULL DEFAULT 'DISCOMFORT',
                severity TEXT NOT NULL DEFAULT 'MODERATE',
                status TEXT NOT NULL DEFAULT 'ACTIVE',
                primary_node_id TEXT NOT NULL,
                laterality TEXT NOT NULL DEFAULT 'NOT_APPLICABLE',
                onset_date INTEGER,
                resolved_date INTEGER,
                user_notes TEXT NOT NULL DEFAULT '',
                ai_summary TEXT,
                ai_summary_updated_at INTEGER,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_episodes_node ON clinical_episodes(primary_node_id, laterality)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS document_anatomy_links (
                id TEXT PRIMARY KEY NOT NULL,
                document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
                node_id TEXT NOT NULL,
                laterality TEXT NOT NULL DEFAULT 'NOT_APPLICABLE',
                is_primary INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL DEFAULT 'MANUAL',
                confidence REAL NOT NULL DEFAULT 1.0,
                user_confirmed INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_doc_anatomy_node ON document_anatomy_links(node_id, laterality)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_doc_anatomy_doc ON document_anatomy_links(document_id)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS document_episode_links (
                document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
                episode_id TEXT NOT NULL REFERENCES clinical_episodes(id) ON DELETE CASCADE,
                source TEXT NOT NULL DEFAULT 'MANUAL',
                confidence REAL NOT NULL DEFAULT 1.0,
                user_confirmed INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (document_id, episode_id)
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_doc_episode_ep ON document_episode_links(episode_id)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS region_ai_summaries (
                region_key TEXT PRIMARY KEY NOT NULL,
                node_id TEXT NOT NULL,
                laterality TEXT NOT NULL,
                summary_markdown TEXT NOT NULL,
                source_fingerprint TEXT NOT NULL,
                generated_at INTEGER NOT NULL
            )""",
        )
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, definition: String) {
        val existing = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0) existing += c.getString(nameIdx)
            }
        }
        if (column !in existing) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createProfileAndSymptomTables(db)
        }
        if (oldVersion < 3) {
            addColumnIfMissing(db, "documents", "clinical_title", "TEXT")
            addColumnIfMissing(db, "documents", "document_type", "TEXT NOT NULL DEFAULT 'OTHER'")
            addColumnIfMissing(db, "documents", "study_date", "INTEGER")
            addColumnIfMissing(db, "documents", "ai_summary", "TEXT")
            addColumnIfMissing(db, "documents", "ai_summary_updated_at", "INTEGER")
            addColumnIfMissing(db, "documents", "classification_status", "TEXT NOT NULL DEFAULT 'UNCLASSIFIED'")
            addColumnIfMissing(db, "documents", "classification_confidence", "REAL")
            addColumnIfMissing(db, "documents", "classification_source", "TEXT NOT NULL DEFAULT 'MANUAL'")
            addColumnIfMissing(db, "documents", "user_locked_fields_json", "TEXT NOT NULL DEFAULT '[]'")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_documents_study_date ON documents(study_date DESC)")
            createAnatomyAndEpisodeTables(db)
        }
        if (oldVersion < 4) {
            addColumnIfMissing(db, "health_profile", "waist_cm", "REAL")
            addColumnIfMissing(db, "health_profile", "neck_cm", "REAL")
            addColumnIfMissing(db, "health_profile", "hip_cm", "REAL")
        }
        if (oldVersion < 5) {
            addColumnIfMissing(db, "health_profile", "wrist_cm", "REAL")
            addColumnIfMissing(db, "health_profile", "forearm_cm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_chest_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_abdomen_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_thigh_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_triceps_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_suprailiac_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_midaxillary_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "skinfold_subscapular_mm", "REAL")
            addColumnIfMissing(db, "health_profile", "ref_body_fat_pct", "REAL")
            addColumnIfMissing(db, "health_profile", "ref_body_fat_source", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "health_profile", "ref_baseline_est_pct", "REAL")
            addColumnIfMissing(db, "health_profile", "preferred_bf_method", "TEXT NOT NULL DEFAULT 'AUTO'")
        }
        if (oldVersion < 6) {
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_obs_time ON health_observations(observed_at DESC, id DESC)")
            db.execSQL("DELETE FROM health_observations WHERE source LIKE 'health-connect:%' AND code IN ('steps', 'energy_burned')")
        }
        if (oldVersion < 7) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS body_composition_history (
                    id TEXT PRIMARY KEY NOT NULL,
                    recorded_at INTEGER NOT NULL,
                    weight_kg REAL,
                    waist_cm REAL,
                    neck_cm REAL,
                    hip_cm REAL,
                    wrist_cm REAL,
                    forearm_cm REAL,
                    body_fat_pct REAL,
                    body_fat_method TEXT NOT NULL DEFAULT '',
                    lean_mass_kg REAL,
                    fat_mass_kg REAL,
                    ffmi REAL,
                    source TEXT NOT NULL DEFAULT 'profile'
                )""",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_body_comp_history_time ON body_composition_history(recorded_at DESC)")
        }
    }

    fun getLocalRevision(): Long = readableDatabase.rawQuery(
        "SELECT value FROM app_metadata WHERE key = 'local_revision'",
        null,
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0).toLongOrNull() ?: 1L else 1L
    }

    fun bumpLocalRevision(db: SQLiteDatabase) {
        db.execSQL(
            "UPDATE app_metadata SET value = CAST(CAST(value AS INTEGER) + 1 AS TEXT) WHERE key = 'local_revision'",
        )
    }

    fun migrateLegacyDataIfNeeded() {
        val db = writableDatabase
        val migrated = db.rawQuery(
            "SELECT value FROM app_metadata WHERE key = 'legacy_migrated'",
            null,
        ).use { it.moveToFirst() }
        if (migrated) return

        db.beginTransaction()
        try {
            migrateLegacyConversations(db)
            migrateLegacyHealthDb(db)
            migrateLegacyDocuments(db)
            db.insertWithOnConflict(
                "app_metadata",
                null,
                ContentValues().apply {
                    put("key", "legacy_migrated")
                    put("value", "1")
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun migrateLegacyConversations(db: SQLiteDatabase) {
        val legacyFile = File(context.noBackupFilesDir, "conversation-history.json")
        if (!legacyFile.exists()) return
        runCatching {
            val bytes = AtomicFile(legacyFile).readFully()
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            val turns = root.optJSONArray("turns") ?: return
            if (turns.length() == 0) return
            val convId = UUID.nameUUIDFromBytes("legacy-conversations".toByteArray()).toString()
            val now = System.currentTimeMillis()
            db.insertWithOnConflict(
                "conversations",
                null,
                ContentValues().apply {
                    put("id", convId)
                    put("title", "Imported History")
                    put("memory_enabled", 1)
                    put("created_at", now)
                    put("updated_at", now)
                },
                SQLiteDatabase.CONFLICT_IGNORE,
            )
            var prevId: String? = null
            for (i in turns.length() - 1 downTo 0) {
                val t = turns.getJSONObject(i)
                val userMsgId = UUID.nameUUIDFromBytes("${t.getString("id")}:u".toByteArray()).toString()
                val asstMsgId = UUID.nameUUIDFromBytes("${t.getString("id")}:a".toByteArray()).toString()
                val ts = t.optLong("createdAt", now)
                db.insertWithOnConflict(
                    "messages",
                    null,
                    ContentValues().apply {
                        put("id", userMsgId)
                        put("conversation_id", convId)
                        put("parent_message_id", prevId)
                        put("role", "USER")
                        put("text", t.getString("prompt"))
                        put("status", "COMPLETED")
                        put("risk_level", "NONE")
                        put("created_at", ts)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
                db.insertWithOnConflict(
                    "messages",
                    null,
                    ContentValues().apply {
                        put("id", asstMsgId)
                        put("conversation_id", convId)
                        put("parent_message_id", userMsgId)
                        put("role", "ASSISTANT")
                        put("text", t.getString("response"))
                        put("status", if (t.optBoolean("interrupted")) "INTERRUPTED" else "COMPLETED")
                        put("risk_level", "NONE")
                        put("created_at", ts + 1)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
                prevId = asstMsgId
            }
            if (prevId != null) {
                db.update(
                    "conversations",
                    ContentValues().apply { put("active_leaf_id", prevId) },
                    "id = ?",
                    arrayOf(convId),
                )
            }
        }
    }

    private fun migrateLegacyHealthDb(db: SQLiteDatabase) {
        val legacyDbFile = context.getDatabasePath("health.db")
        if (!legacyDbFile.exists()) return
        runCatching {
            SQLiteDatabase.openDatabase(legacyDbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
                old.rawQuery("SELECT id, label, value, source, recorded_at FROM health_entry", null).use { c ->
                    while (c.moveToNext()) {
                        val raw = c.getString(2)
                        val numeric = Regex("""[-+]?\d+(?:[.,]\d+)?""").find(raw)?.value?.replace(',', '.')
                        db.insertWithOnConflict(
                            "health_observations",
                            null,
                            ContentValues().apply {
                                put("id", c.getString(0))
                                put("code", c.getString(1).lowercase())
                                put("label", c.getString(1))
                                put("raw_value", raw)
                                put("numeric_value", numeric)
                                put("unit", "")
                                put("reference_range", "")
                                put("source", c.getString(3))
                                put("verification_status", if (c.getString(3) == "manual") "CONFIRMED" else "IMPORTED")
                                put("observed_at", c.getLong(4))
                            },
                            SQLiteDatabase.CONFLICT_IGNORE,
                        )
                    }
                }
            }
        }
    }

    private fun migrateLegacyDocuments(db: SQLiteDatabase) {
        val dir = File(context.noBackupFilesDir, "documents")
        if (!dir.isDirectory) return
        val extensions = mapOf("pdf" to "application/pdf", "jpg" to "image/jpeg", "png" to "image/png")
        dir.listFiles().orEmpty().filter { it.isFile && it.extension in extensions }.forEach { file ->
            val id = file.nameWithoutExtension
            val mime = extensions.getValue(file.extension)
            db.insertWithOnConflict(
                "documents",
                null,
                ContentValues().apply {
                    put("id", id)
                    put("display_name", file.name)
                    put("mime", mime)
                    put("size_bytes", file.length())
                    put("sha256", "")
                    put("page_count", 0)
                    put("ocr_status", "PENDING")
                    put("created_at", file.lastModified())
                },
                SQLiteDatabase.CONFLICT_IGNORE,
            )
        }
    }

    companion object {
        const val DB_NAME = "opensanum.db"
        const val DB_VERSION = 7
    }
}
