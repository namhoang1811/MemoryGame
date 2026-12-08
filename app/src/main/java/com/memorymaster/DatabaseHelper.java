package com.memorymaster;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class DatabaseHelper extends SQLiteOpenHelper {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final String TABLE = "wins";
    private static DatabaseHelper instance;

    static synchronized DatabaseHelper get(Context context) {
        if (instance == null) {
            instance = new DatabaseHelper(context.getApplicationContext());
        }
        return instance;
    }

    private DatabaseHelper(Context context) {
        super(context, "memory_master.db", null, 2);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE wins (game_id TEXT PRIMARY KEY NOT NULL, "
                + "board TEXT NOT NULL, tries INTEGER NOT NULL, "
                + "duration_ms INTEGER NOT NULL, won_at_ms INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Giữ lại lịch sử đã có nếu cài đè bản cũ cùng chữ ký.
        if (oldVersion == 1) {
            onCreate(db);
            db.execSQL("INSERT OR IGNORE INTO wins "
                    + "SELECT id, CASE board WHEN 'EASY' THEN '4x4' WHEN 'MEDIUM' THEN '4x5' "
                    + "WHEN 'HARD' THEN '4x6' WHEN 'EXPERT' THEN '5x6' "
                    + "WHEN 'MASTER' THEN '6x6' END, attempts, elapsedMs, completedAt "
                    + "FROM GameHistory WHERE board IN ('EASY','MEDIUM','HARD','EXPERT','MASTER')");
        }
    }

    void saveWin(String id, String board, int tries, long durationMs, long wonAtMs) {
        ContentValues values = new ContentValues();
        values.put("game_id", id);
        values.put("board", board);
        values.put("tries", tries);
        values.put("duration_ms", durationMs);
        values.put("won_at_ms", wonAtMs);
        getWritableDatabase().insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    List<Win> readWins() {
        List<Win> wins = new ArrayList<>();
        String[] columns = {"board", "tries", "duration_ms", "won_at_ms"};
        try (Cursor cursor = getReadableDatabase().query(TABLE, columns, null, null,
                null, null, "won_at_ms DESC, rowid DESC")) {
            while (cursor.moveToNext()) {
                wins.add(new Win(cursor.getString(0), cursor.getInt(1),
                        cursor.getLong(2), cursor.getLong(3)));
            }
        }
        return wins;
    }

    static final class Win {
        final String board;
        final int tries;
        final long durationMs;
        final long wonAtMs;

        Win(String board, int tries, long durationMs, long wonAtMs) {
            this.board = board;
            this.tries = tries;
            this.durationMs = durationMs;
            this.wonAtMs = wonAtMs;
        }
    }
}
