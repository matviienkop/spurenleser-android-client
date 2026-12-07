package pl.pasha.spurenleser;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AppLockStateTest {
    @Test public void coldStartRequiresAuthentication() {
        AppLockState state = new AppLockState();
        state.started();
        assertFalse(state.isUnlocked());
    }
    @Test public void backgroundRequiresFreshAuthentication() {
        AppLockState state = new AppLockState();
        state.started();
        state.unlock();
        state.stopped(false);
        state.started();
        assertFalse(state.isUnlocked());
    }
    @Test public void internalNavigationKeepsAuthentication() {
        AppLockState state = new AppLockState();
        state.started();
        state.unlock();
        state.started();
        state.stopped(false);
        assertTrue(state.isUnlocked());
        state.stopped(false);
        assertFalse(state.isUnlocked());
    }
    @Test public void rotationKeepsAuthentication() {
        AppLockState state = new AppLockState();
        state.started();
        state.unlock();
        state.stopped(true);
        state.started();
        assertTrue(state.isUnlocked());
    }
    @Test public void rotationDoesNotUnlockUnauthenticatedSession() {
        AppLockState state = new AppLockState();
        state.started();
        state.stopped(true);
        state.started();
        assertFalse(state.isUnlocked());
    }
}
