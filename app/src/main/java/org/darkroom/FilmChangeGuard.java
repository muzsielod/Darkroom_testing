/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** A watched film may change only after all detected work and storage checks are clear. */
final class FilmChangeGuard {
    static boolean canChange(boolean running, boolean stopped, boolean recoveryBlocked,
            int pending, int outstanding, boolean scanFailed) {
        return running && !stopped && !recoveryBlocked && pending == 0
                && outstanding == 0 && !scanFailed;
    }

    private FilmChangeGuard() {}
}
