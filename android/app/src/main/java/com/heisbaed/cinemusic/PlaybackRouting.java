package com.heisbaed.cinemusic;

/** Local playback must survive unavailable account/device coordination. */
final class PlaybackRouting {
    private PlaybackRouting() {}

    static boolean localDownload(boolean tv, boolean saved, boolean markedOffline, long downloadBytes) {
        return !tv && (saved || markedOffline || downloadBytes > 0);
    }

    static boolean remoteAvailable(String self, String owner, long expiresAt, long updatedAt, long now) {
        return !owner.isEmpty() && !self.equals(owner) && expiresAt > now
            && updatedAt > now - 35000 && updatedAt <= now + 5000;
    }

    static boolean currentRequest(long request, long latest, String user, String currentUser) {
        return request == latest && user.equals(currentUser);
    }

    static long profileDeadline(long now, long deadline, int profilesLeft) {
        return now + Math.max(0, deadline - now) / Math.max(1, profilesLeft);
    }
}
