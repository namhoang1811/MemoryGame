package com.memorymaster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;

final class Game {
    static final int NONE = -1;
    static final int[] COLUMNS = {4, 4, 4, 5, 6};
    static final int[] ROWS = {4, 5, 6, 6, 6};

    final int size;
    final int deck;
    final String id;
    final int[] faces;
    final boolean[] matched;
    int first = NONE;
    int second = NONE;
    int tries;
    int score;

    Game(int size, int deck) {
        this(size, deck, UUID.randomUUID().toString(), shuffledFaces(size),
                new boolean[COLUMNS[size] * ROWS[size]]);
    }

    Game(int size, int deck, String id, int[] faces, boolean[] matched) {
        this.size = size;
        this.deck = deck;
        this.id = id;
        this.faces = faces;
        this.matched = matched;
    }

    private static int[] shuffledFaces(int size) {
        int count = COLUMNS[size] * ROWS[size];
        ArrayList<Integer> cards = new ArrayList<>(count);
        for (int i = 0; i < count / 2; i++) {
            cards.add(i);
            cards.add(i);
        }
        Collections.shuffle(cards);
        int[] faces = new int[count];
        for (int i = 0; i < count; i++) {
            faces[i] = cards.get(i);
        }
        return faces;
    }

    boolean select(int index) {
        // Hai thẻ khác nhau đang mở thì bỏ qua mọi lần chạm tiếp theo.
        if (second != NONE || matched[index] || index == first) return false;
        if (first == NONE) {
            first = index;
        } else {
            second = index;
            tries++;
            if (faces[first] == faces[second]) {
                matched[first] = true;
                matched[second] = true;
                score++;
                closePair();
            }
        }
        return true;
    }

    boolean isOpen(int index) {
        return index == first || index == second;
    }

    boolean isComplete() {
        return score == faces.length / 2;
    }

    void closePair() {
        first = NONE;
        second = NONE;
    }
}
