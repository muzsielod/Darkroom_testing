/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.util.ArrayList;
import java.util.List;

/** Stable brand order, preserving catalog order within each column. */
final class FilmGrid {
    private static final String[] BRANDS = {"Fujifilm", "Kodak", "CineStill", "Ilford",
        "Agfa", "Lomography", "Special", "Other", "Favourites", "Recent"};
    private final List<List<Integer>> groups = new ArrayList<List<Integer>>();
    private final int[] rows = new int[BRANDS.length];
    private int column;

    FilmGrid(List<FilmStock> stocks, int selected) {
        for (String brand : BRANDS) groups.add(new ArrayList<Integer>());
        for (int i = 0; i < stocks.size(); i++) {
            FilmStock film = stocks.get(i);
            int b = brandOf(film);
            if (i == selected) {
                column = b;
                rows[b] = groups.get(b).size();
            }
            groups.get(b).add(i);
        }
    }

    void shortcuts(List<Integer> favourites, List<Integer> recent) {
        int selected = at(0,0);
        int fav = BRANDS.length-2, last = fav+1;
        groups.set(fav, favourites);
        groups.set(last, recent);
        rows[fav] = rows[last] = 0;
        if (column < fav) return;
        int index = groups.get(column).indexOf(selected);
        if (index >= 0) rows[column] = index;
        else for (int i=0; i<fav; i++) {
            int original = groups.get(i).indexOf(selected);
            if (original >= 0) { column=i; rows[i]=original; break; }
        }
    }

    static String brandName(FilmStock film) { return BRANDS[brandOf(film)]; }

    void remember(FilmStock film, int index) {
        int b = brandOf(film);
        int row = groups.get(b).indexOf(index);
        if (b != column && row >= 0) rows[b] = row;
    }

    private static int brandOf(FilmStock film) {
        if (film.spectral || film.name.startsWith("Full Spectrum")) return 6;
        for (int i = 0; i < 6; i++)
            if (film.name.regionMatches(true, 0, BRANDS[i], 0, BRANDS[i].length())) return i;
        return 7;
    }

    private int adjacent(int direction) {
        int b = column;
        do { b = (b + direction + groups.size()) % groups.size(); }
        while (groups.get(b).isEmpty());
        return b;
    }

    String brand(int direction) { return BRANDS[adjacent(direction)]; }
    int count() { return groups.get(column).size(); }
    int row() { return rows[column]; }
    int at(int dx, int dy) {
        int b = adjacent(dx);
        List<Integer> group = groups.get(b);
        return group.get((rows[b] + dy + group.size()) % group.size());
    }
    void move(int dx, int dy) {
        column = adjacent(dx);
        rows[column] = (row() + dy + count()) % count();
    }
}
