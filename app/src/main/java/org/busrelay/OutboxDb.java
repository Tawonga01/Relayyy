package org.busrelay;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Durable queue. Each destination progresses independently and each destination
 * sends its oldest message first. A failed URL cannot block another URL.
 */
final class OutboxDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "bus_relay_outbox.db";
    private static final long SENT_TTL = 7L * 24 * 3600 * 1000;
    private static final String HEAD_ONLY =
        " NOT EXISTS (SELECT 1 FROM outbox prior WHERE prior.endpoint=o.endpoint" +
        " AND (prior.received_at < o.received_at" +
        " OR (prior.received_at=o.received_at AND prior.id<o.id)))";

    private final Context appContext;

    OutboxDb(Context c) {
        super(c, DB_NAME, null, 3);
        appContext = c.getApplicationContext();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE outbox (" +
            "id TEXT PRIMARY KEY, payload TEXT NOT NULL, notif_key TEXT, signature TEXT," +
            "endpoint TEXT NOT NULL, received_at INTEGER NOT NULL," +
            "attempts INTEGER NOT NULL DEFAULT 0," +
            "next_attempt_at INTEGER NOT NULL DEFAULT 0," +
            "last_status INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE sent (id TEXT PRIMARY KEY, sent_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE endpoint_cooldown (" +
            "endpoint TEXT PRIMARY KEY, next_allowed_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_outbox_order ON outbox(endpoint,received_at,id)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN endpoint TEXT NOT NULL DEFAULT ''");
            String oldUrl = RelayConfig.legacyEndpoint(appContext);
            if (RelayConfig.validHttps(oldUrl))
                db.execSQL("UPDATE outbox SET endpoint=? WHERE endpoint=''",
                    new Object[]{oldUrl});
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN next_attempt_at INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE outbox ADD COLUMN last_status INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE TABLE IF NOT EXISTS endpoint_cooldown (" +
                "endpoint TEXT PRIMARY KEY, next_allowed_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_outbox_order " +
                "ON outbox(endpoint,received_at,id)");
        }
    }

    synchronized boolean add(String id, String payload, String notificationKey,
                             String signature, String endpoint) {
        if (!RelayConfig.validHttps(endpoint)) return false;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor c = db.rawQuery("SELECT 1 FROM sent WHERE id=?", new String[]{id})) {
                if (c.moveToFirst()) {
                    db.setTransactionSuccessful();
                    return false;
                }
            }
            ContentValues row = new ContentValues();
            row.put("id", id);
            row.put("payload", payload);
            row.put("notif_key", notificationKey);
            row.put("signature", signature);
            row.put("endpoint", endpoint);
            row.put("received_at", System.currentTimeMillis());
            int ignored = 0;
            boolean inserted =
                db.insertWithOnConflict("outbox", null, row,
                    SQLiteDatabase.CONFLICT_IGNORE) != -1;
            db.setTransactionSuccessful();
            return inserted;
        } finally {
            db.endTransaction();
        }
    }

    /** Oldest DUE message per destination. Other destinations are not blocked. */
    synchronized Item nextReady(long nowMs) {
        String sql = "SELECT o.id,o.payload,o.notif_key,o.signature,o.endpoint," +
            "o.attempts,o.next_attempt_at FROM outbox o" +
            " LEFT JOIN endpoint_cooldown cool ON cool.endpoint=o.endpoint" +
            " WHERE o.next_attempt_at<=? AND COALESCE(cool.next_allowed_at,0)<=?" +
            " AND" + HEAD_ONLY +
            " ORDER BY o.received_at ASC,o.id ASC LIMIT 1";
        String t = String.valueOf(nowMs);
        try (Cursor c = getReadableDatabase().rawQuery(sql, new String[]{t, t})) {
            if (!c.moveToFirst()) return null;
            return new Item(c.getString(0), c.getString(1), c.getString(2),
                c.getString(3), c.getString(4), c.getInt(5), c.getLong(6));
        }
    }

    /** Next time any destination's HEAD can be attempted. -1 means empty. */
    synchronized long nextDueAt() {
        String sql = "SELECT MIN(MAX(o.next_attempt_at," +
            "COALESCE(cool.next_allowed_at,0))) FROM outbox o" +
            " LEFT JOIN endpoint_cooldown cool ON cool.endpoint=o.endpoint" +
            " WHERE" + HEAD_ONLY;
        try (Cursor c = getReadableDatabase().rawQuery(sql, null)) {
            return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : -1;
        }
    }

    synchronized boolean isPending(String notificationKey) {
        try (Cursor c = getReadableDatabase().rawQuery(
            "SELECT 1 FROM outbox WHERE notif_key=? LIMIT 1",
            new String[]{notificationKey})) {
            return c.moveToFirst();
        }
    }

    synchronized int count() {
        try (Cursor c = getReadableDatabase().rawQuery(
            "SELECT COUNT(*) FROM outbox", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** A 2xx acknowledgement is the only point when an event leaves the outbox. */
    synchronized void delivered(String id, String endpoint, boolean isSlack) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            ContentValues sent = new ContentValues();
            sent.put("id", id);
            sent.put("sent_at", now);
            db.insertWithOnConflict("sent", null, sent,
                SQLiteDatabase.CONFLICT_REPLACE);
            db.delete("outbox", "id=?", new String[]{id});
            if (isSlack) {
                ContentValues cooldown = new ContentValues();
                cooldown.put("endpoint", endpoint);
                cooldown.put("next_allowed_at", now + 1_200);
                db.insertWithOnConflict("endpoint_cooldown", null, cooldown,
                    SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.delete("sent", "sent_at < ?",
                new String[]{String.valueOf(now - SENT_TTL)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Save retry schedule on disk, not just in a JobScheduler callback. */
    synchronized void failed(String id, int status, long nextAttemptAt) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE outbox SET attempts=attempts+1," +
            "last_status=?,next_attempt_at=? WHERE id=?",
            new Object[]{status, nextAttemptAt, id});
    }

    static final class Item {
        final String id, payload, key, signature, endpoint;
        final int attempts;
        final long nextAttemptAt;

        Item(String id, String payload, String key, String signature,
             String endpoint, int attempts, long nextAttemptAt) {
            this.id=id;
            this.payload=payload;
            this.key=key;
            this.signature=signature;
            this.endpoint=endpoint;
            this.attempts=attempts;
            this.nextAttemptAt=nextAttemptAt;
        }
    }
}
