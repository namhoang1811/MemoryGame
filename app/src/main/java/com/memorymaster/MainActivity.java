package com.memorymaster;

import android.content.SharedPreferences;
import android.database.sqlite.SQLiteException;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends AppCompatActivity {
    private static final long SHOW_MISMATCH_MS = 700L;
    private static final String TAG = "MemoryMaster";
    private static final String MUSIC = "music";
    private static final String DECK = "deck";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideMismatch = this::hideMismatch;

    private SharedPreferences preferences;
    private DatabaseHelper database;
    private MediaPlayer musicPlayer;
    private Spinner boardSpinner;
    private GridLayout grid;
    private TextView tries;
    private TextView score;
    private TextView boardCaption;
    private ImageButton[] buttons = new ImageButton[0];
    private String[] boardSizes;
    private Game game;
    private boolean resumed;
    private boolean musicError;
    private long hideAt;
    private long startedAt;
    private long durationMs;
    private long wonAtMs;
    private AlertDialog dialog;
    private int currentDialog;
    private int restoreDialog;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        View screen = findViewById(R.id.screen);
        ViewCompat.setOnApplyWindowInsetsListener(screen, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(screen);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        preferences = getSharedPreferences("memory_game_preferences", MODE_PRIVATE);
        database = DatabaseHelper.get(this);
        boardSpinner = findViewById(R.id.board_spinner);
        grid = findViewById(R.id.board_grid);
        View gridContainer = (View) grid.getParent();
        gridContainer.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) sizeGridCards();
        });
        tries = findViewById(R.id.tries);
        score = findViewById(R.id.score);
        boardCaption = findViewById(R.id.board_caption);
        boardSizes = getResources().getStringArray(R.array.board_sizes);
        setSpinnerItems(boardSpinner, R.array.board_sizes);
        findViewById(R.id.new_game).setOnClickListener(view -> startGame());

        if (state != null) restoreGame(state);
        createGrid();
        showBoardState();
    }

    private void setSpinnerItems(Spinner spinner, int arrayId) {
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(
                this, arrayId, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private void startGame() {
        handler.removeCallbacks(hideMismatch);
        hideAt = 0;
        startedAt = 0;
        durationMs = 0;
        wonAtMs = 0;
        game = new Game(boardSpinner.getSelectedItemPosition(), preferences.getInt(DECK, 0));
        createGrid();
        showBoardState();
    }

    private void createGrid() {
        grid.removeAllViews();
        if (game == null) return;

        int columns = Game.COLUMNS[game.size];
        grid.setColumnCount(columns);
        grid.setRowCount(Game.ROWS[game.size]);
        buttons = new ImageButton[game.faces.length];
        for (int index = 0; index < buttons.length; index++) {
            ImageButton button = (ImageButton) getLayoutInflater()
                    .inflate(R.layout.item_card, grid, false);
            int cardIndex = index;
            button.setOnClickListener(view -> turnCard(cardIndex));
            buttons[index] = button;
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(index / columns), GridLayout.spec(index % columns));
            grid.addView(button, params);
        }
        sizeGridCards();
    }

    private void sizeGridCards() {
        if (game == null) return;
        View container = (View) grid.getParent();
        int available = container.getWidth() - container.getPaddingLeft() - container.getPaddingRight();
        if (available <= 0) return;
        int columns = Game.COLUMNS[game.size];
        int gap = Math.round(getResources().getDisplayMetrics().density * 3);
        int max = Math.round(getResources().getDisplayMetrics().density * 75);
        int side = Math.max(1, Math.min(max, available / columns - gap * 2));
        for (ImageButton button : buttons) {
            GridLayout.LayoutParams params = (GridLayout.LayoutParams) button.getLayoutParams();
            params.width = side;
            params.height = side;
            params.setMargins(gap, gap, gap, gap);
            button.setLayoutParams(params);
        }
    }

    private void showBoardState() {
        tries.setText(getString(R.string.tries, game == null ? 0 : game.tries));
        score.setText(getString(R.string.score, game == null ? 0 : game.score));
        if (game == null) {
            boardCaption.setText(R.string.ready);
            return;
        }
        boardCaption.setText(getString(R.string.game_header, boardSizes[game.size],
                game.faces.length / 2));

        for (int index = 0; index < buttons.length; index++) {
            ImageButton button = buttons[index];
            if (game.matched[index]) {
                button.setVisibility(View.INVISIBLE);
                continue;
            }
            boolean open = game.isOpen(index);
            if (!Boolean.valueOf(open).equals(button.getTag())) {
                button.setTag(open);
                button.setBackgroundResource(open ? R.drawable.card_face : R.drawable.card_back);
                int face = game.faces[index];
                button.setImageResource(open ? CardArt.IMAGES[game.deck][face] : R.drawable.card_symbol);
                button.setContentDescription(open
                        ? getString(R.string.card_open, index + 1, CardArt.NAMES[game.deck][face])
                        : getString(R.string.card_hidden, index + 1));
            }
        }
    }

    private void turnCard(int index) {
        if (!resumed || !game.select(index)) return;
        if (startedAt == 0) startedAt = SystemClock.elapsedRealtime();

        if (game.second != Game.NONE) {
            hideAt = SystemClock.uptimeMillis() + SHOW_MISMATCH_MS;
            handler.postDelayed(hideMismatch, SHOW_MISMATCH_MS);
        }

        showBoardState();
        if (game.isComplete()) {
            pauseTimer();
            wonAtMs = System.currentTimeMillis();
            saveWin();
            showWin();
        }
    }

    private void hideMismatch() {
        hideAt = 0;
        if (game != null && game.second != Game.NONE) {
            game.closePair();
            showBoardState();
        }
    }

    private long elapsed() {
        return durationMs + (startedAt == 0 ? 0 : SystemClock.elapsedRealtime() - startedAt);
    }

    private void pauseTimer() {
        durationMs = elapsed();
        startedAt = 0;
    }

    private void saveWin() {
        String id = game.id;
        String board = boardSizes[game.size];
        int resultTries = game.tries;
        long resultDuration = durationMs;
        long resultDate = wonAtMs;
        DatabaseHelper.IO.execute(() -> {
            try {
                database.saveWin(id, board, resultTries, resultDuration, resultDate);
            } catch (SQLiteException error) {
                Log.e(TAG, "Không lưu được kết quả", error);
                handler.post(() -> {
                    if (resumed && !isFinishing()) {
                        Toast.makeText(this, R.string.history_write_error, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("dialog", currentDialog);
        if (game == null) return;

        // Giữ nguyên bàn cờ và hai thẻ đang mở khi xoay màn hình.
        state.putInt("size", game.size);
        state.putInt("deck", game.deck);
        state.putString("game_id", game.id);
        state.putIntArray("faces", game.faces.clone());
        state.putBooleanArray("matched", game.matched.clone());
        state.putInt("first", game.first);
        state.putInt("second", game.second);
        state.putInt("tries", game.tries);
        state.putInt("score", game.score);
        state.putLong("hide_at", hideAt);
        state.putLong("duration", elapsed());
        state.putLong("won_at", wonAtMs);
    }

    private void restoreGame(Bundle state) {
        restoreDialog = state.getInt("dialog");
        if (!state.containsKey("size")) return;

        game = new Game(state.getInt("size"), state.getInt("deck"), state.getString("game_id"),
                state.getIntArray("faces"), state.getBooleanArray("matched"));
        game.first = state.getInt("first", Game.NONE);
        game.second = state.getInt("second", Game.NONE);
        game.tries = state.getInt("tries");
        game.score = state.getInt("score");
        hideAt = state.getLong("hide_at");
        durationMs = state.getLong("duration");
        wonAtMs = state.getLong("won_at");
        if (game.isComplete()) saveWin();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (game != null && !game.isComplete()) {
            if (game.tries > 0 || game.first != Game.NONE) startedAt = SystemClock.elapsedRealtime();
            if (game.second != Game.NONE) {
                long remaining = hideAt - SystemClock.uptimeMillis();
                if (remaining > 0) handler.postDelayed(hideMismatch, remaining);
                else hideMismatch();
            }
        }
        updateMusic();

        int pending = restoreDialog;
        restoreDialog = 0;
        if (pending == R.id.action_settings) showSettings();
        else if (pending == R.id.action_history) showHistory();
        else if (pending == R.id.action_about) showAbout();
        else if (pending == R.string.win && game != null && game.isComplete()) showWin();
    }

    @Override
    protected void onPause() {
        resumed = false;
        pauseTimer();
        handler.removeCallbacks(hideMismatch);
        updateMusic();
        super.onPause();
    }

    private void updateMusic() {
        if (!resumed || !preferences.getBoolean(MUSIC, true)) {
            if (musicPlayer != null && musicPlayer.isPlaying()) musicPlayer.pause();
            return;
        }
        if (musicError) return;
        if (musicPlayer == null) {
            musicPlayer = MediaPlayer.create(this, R.raw.background);
            if (musicPlayer == null) {
                musicError = true;
                return;
            }
            musicPlayer.setOnErrorListener((player, what, extra) -> {
                musicError = true;
                releaseMusic();
                return true;
            });
            musicPlayer.setLooping(true);
            musicPlayer.setVolume(.55f, .55f);
        }
        if (!musicPlayer.isPlaying()) musicPlayer.start();
    }

    private void releaseMusic() {
        if (musicPlayer != null) {
            musicPlayer.release();
            musicPlayer = null;
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (dialog != null) dialog.dismiss();
        releaseMusic();
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_settings) showSettings();
        else if (id == R.id.action_history) showHistory();
        else if (id == R.id.action_about) showAbout();
        else return super.onOptionsItemSelected(item);
        return true;
    }

    private void showDialog(AlertDialog next, int type) {
        if (dialog != null) dialog.dismiss();
        dialog = next;
        currentDialog = type;
        next.setOnDismissListener(window -> {
            if (dialog == next) {
                dialog = null;
                currentDialog = 0;
            }
        });
        next.show();
    }

    private void showSettings() {
        View content = getLayoutInflater().inflate(R.layout.dialog_settings, null);
        SwitchCompat music = content.findViewById(R.id.music_switch);
        music.setChecked(preferences.getBoolean(MUSIC, true));
        music.setOnCheckedChangeListener((button, enabled) -> {
            preferences.edit().putBoolean(MUSIC, enabled).apply();
            updateMusic();
        });

        Spinner deckSpinner = content.findViewById(R.id.deck_spinner);
        setSpinnerItems(deckSpinner, R.array.deck_names);
        deckSpinner.setSelection(preferences.getInt(DECK, 0));
        deckSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (preferences.getInt(DECK, 0) != position) {
                    preferences.edit().putInt(DECK, position).apply();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        showDialog(new AlertDialog.Builder(this).setTitle(R.string.settings).setView(content)
                .setPositiveButton(R.string.done, null).create(), R.id.action_settings);
    }

    private void showAbout() {
        View content = getLayoutInflater().inflate(R.layout.dialog_about, null);
        showDialog(new AlertDialog.Builder(this).setTitle(R.string.about).setView(content)
                .setPositiveButton(R.string.done, null).create(), R.id.action_about);
    }

    private void showWin() {
        String summary = getString(R.string.win_summary, boardSizes[game.size], game.tries,
                game.score, formatDuration(durationMs));
        showDialog(new AlertDialog.Builder(this).setTitle(R.string.win).setMessage(summary)
                .setNegativeButton(R.string.done, null)
                .setPositiveButton(R.string.start_again, (window, which) -> startGame())
                .create(), R.string.win);
    }

    private void showHistory() {
        AlertDialog loading = new AlertDialog.Builder(this).setTitle(R.string.history)
                .setMessage(R.string.loading_history).setPositiveButton(R.string.done, null).create();
        showDialog(loading, R.id.action_history);

        // Đọc và ghi SQLite cùng một hàng đợi để kết quả mới xuất hiện đúng lúc.
        DatabaseHelper.IO.execute(() -> {
            try {
                List<DatabaseHelper.Win> wins = database.readWins();
                handler.post(() -> {
                    if (isDestroyed() || dialog != loading || !loading.isShowing()) return;
                    if (wins.isEmpty()) {
                        loading.setMessage(getString(R.string.no_history));
                        return;
                    }
                    List<String> rows = new ArrayList<>();
                    for (DatabaseHelper.Win win : wins) {
                        Date date = new Date(win.wonAtMs);
                        String dateTime = DateFormat.getDateFormat(this).format(date) + " "
                                + DateFormat.getTimeFormat(this).format(date);
                        rows.add(getString(R.string.history_item, win.board, win.tries,
                                formatDuration(win.durationMs), dateTime));
                    }
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                            android.R.layout.simple_list_item_1, rows);
                    showDialog(new AlertDialog.Builder(this).setTitle(R.string.history)
                            .setAdapter(adapter, null).setPositiveButton(R.string.done, null)
                            .create(), R.id.action_history);
                });
            } catch (SQLiteException error) {
                Log.e(TAG, "Không đọc được lịch sử", error);
                handler.post(() -> {
                    if (!isDestroyed() && dialog == loading && loading.isShowing()) {
                        loading.setMessage(getString(R.string.history_read_error));
                    }
                });
            }
        });
    }

    private String formatDuration(long ms) {
        long seconds = ms / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
