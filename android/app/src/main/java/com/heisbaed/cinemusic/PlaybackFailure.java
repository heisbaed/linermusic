package com.heisbaed.cinemusic;

import java.io.IOException;
import java.util.Locale;

/** Keep actionable UI errors separate from private source diagnostics. */
final class PlaybackFailure extends IOException {
    final String category, userMessage;
    final boolean retryable;
    PlaybackFailure(String category, boolean retryable, String userMessage, String detail) {
        super(detail); this.category=category; this.retryable=retryable; this.userMessage=userMessage;
    }
    static PlaybackFailure from(Throwable error) {
        if(error instanceof PlaybackFailure)return (PlaybackFailure)error;
        String detail=error==null?"Unknown playback failure":String.valueOf(error.getMessage());
        String text=detail.toLowerCase(Locale.ROOT);
        if(text.contains("bot check")||text.contains("http 429"))return new PlaybackFailure("source_busy",false,"The music source is temporarily limiting requests. Try again shortly, or play a completed download.",detail);
        if(text.contains("age-restricted")||text.contains("drm")||text.contains("source unavailable")||text.contains("login_required"))return new PlaybackFailure("unavailable",false,"This recording is unavailable from its source. Try another recording or a completed download.",detail);
        if(text.contains("http 403")||text.contains("http 410"))return new PlaybackFailure("expired_source",true,"This audio connection expired. Tap Play to reconnect.",detail);
        if(text.contains("media3 error 4")||text.contains("media3 error 3"))return new PlaybackFailure("decoder",true,"This recording could not be decoded. Try another recording or a completed download.",detail);
        return new PlaybackFailure("connection",true,"The audio connection was interrupted. Check your connection and tap Play to retry.",detail);
    }
}
