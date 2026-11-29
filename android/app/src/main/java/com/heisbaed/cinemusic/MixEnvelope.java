package com.heisbaed.cinemusic;

/** Volume envelopes only; these do not claim tempo sync or harmonic analysis. */
final class MixEnvelope {
    static String style(String value) {
        return "linear".equals(value)||"rise".equals(value)||"dip".equals(value)?value:"smooth";
    }
    static float[] gains(String style, float position) {
        float p=Math.max(0,Math.min(1,position));
        if("linear".equals(style))return new float[]{1-p,p};
        if("dip".equals(style))return new float[]{(float)Math.pow(1-p,2),(float)Math.pow(p,2)};
        float t="rise".equals(style)?p*p:p;
        return new float[]{(float)Math.cos(t*Math.PI/2),(float)Math.sin(t*Math.PI/2)};
    }
}
