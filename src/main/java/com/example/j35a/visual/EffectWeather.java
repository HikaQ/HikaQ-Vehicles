package com.example.j35a.visual;

/** Render-only gain. The stored replay transition, ribbon length and cell positions stay intact. */
public record EffectWeather(float vapour, float trail, float fire, float glow) {
    public static EffectWeather of(float rain, float thunder, float night) {
        float wet=Math.clamp(rain,0,1), storm=Math.min(wet,Math.clamp(thunder,0,1));
        float dark=Math.clamp(night,0,1);
        return new EffectWeather(.92f+.29f*wet+.08f*storm-.10f*dark,
                .95f+.18f*wet-.11f*storm-.13f*dark,
                1-.16f*wet-.09f*storm-.20f*dark,1-.10f*wet-.21f*dark);
    }
}
