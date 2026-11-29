package com.heisbaed.cinemusic;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Read a signed stream through bounded ranges, including after seeks. */
final class BoundedAudioSource implements DataSource {
    static final int CHUNK_BYTES = 256 * 1024;
    private final DataSource upstream;
    private DataSpec original;
    private long position, remaining, chunkRemaining;
    private boolean opened;
    BoundedAudioSource(DataSource.Factory factory) { upstream = factory.createDataSource(); }
    @Override public void addTransferListener(TransferListener listener) { upstream.addTransferListener(listener); }
    @Override public long open(DataSpec spec) throws IOException {
        original = spec; position = spec.position; remaining = spec.length;
        if (remaining == 0) return 0;
        openChunk();
        return remaining;
    }
    private void openChunk() throws IOException {
        long requested = remaining == C.LENGTH_UNSET ? CHUNK_BYTES : Math.min(CHUNK_BYTES, remaining);
        if (requested <= 0) return;
        DataSpec bounded = original.buildUpon().setPosition(position).setLength(requested).build();
        // Mark before opening: callers still close a failed connection.
        opened = true;
        long resolved = upstream.open(bounded);
        chunkRemaining = resolved == C.LENGTH_UNSET ? requested : Math.min(requested, resolved);
        long total = totalLength(upstream.getResponseHeaders());
        if (total >= 0) {
            long available = Math.max(0, total - position);
            remaining = remaining == C.LENGTH_UNSET ? available : Math.min(remaining, available);
            chunkRemaining = Math.min(chunkRemaining, remaining);
        } else if (resolved != C.LENGTH_UNSET && resolved < requested) {
            remaining = remaining == C.LENGTH_UNSET ? resolved : Math.min(remaining, resolved);
        }
    }
    static long totalLength(Map<String,List<String>> headers) {
        for (Map.Entry<String,List<String>> header : headers.entrySet()) {
            if (!"Content-Range".equalsIgnoreCase(header.getKey())) continue;
            for (String value : header.getValue()) {
                int slash = value.lastIndexOf('/');
                if (slash < 0) continue;
                try { return Long.parseLong(value.substring(slash + 1).trim()); }
                catch (NumberFormatException ignored) { /* Unknown total stays unseekable until known. */ }
            }
        }
        return C.LENGTH_UNSET;
    }
    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) return 0;
        while (true) {
            if (remaining == 0) return C.RESULT_END_OF_INPUT;
            if (chunkRemaining == 0) {
                closeChunk(); openChunk();
                if (chunkRemaining == 0) return C.RESULT_END_OF_INPUT;
            }
            int count = upstream.read(buffer, offset, (int)Math.min(length, chunkRemaining));
            if (count == C.RESULT_END_OF_INPUT) {
                if (chunkRemaining > 0) throw new java.io.EOFException("Audio range ended before its declared length");
                continue;
            }
            position += count; chunkRemaining -= count;
            if (remaining != C.LENGTH_UNSET) remaining -= count;
            return count;
        }
    }
    @Override public Uri getUri() { return upstream.getUri(); }
    @Override public Map<String,List<String>> getResponseHeaders() { return upstream.getResponseHeaders(); }
    private void closeChunk() throws IOException { if (opened) { opened = false; upstream.close(); } }
    @Override public void close() throws IOException { try { closeChunk(); } finally { original = null; remaining = 0; chunkRemaining = 0; } }
}
