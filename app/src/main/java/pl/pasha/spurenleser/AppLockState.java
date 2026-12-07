package pl.pasha.spurenleser;

final class AppLockState {
    private int started;
    private boolean unlocked;

    void started() { started++; }
    void stopped(boolean changingConfiguration) {
        started--;
        if (started == 0 && !changingConfiguration) unlocked = false;
    }
    void unlock() { unlocked = true; }
    boolean isUnlocked() { return unlocked; }
}
