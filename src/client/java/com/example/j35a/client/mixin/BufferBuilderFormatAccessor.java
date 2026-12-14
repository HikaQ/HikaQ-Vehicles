package com.example.j35a.client.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read the actual negotiated format, including optional Iris attributes. */
@Mixin(BufferBuilder.class)
public interface BufferBuilderFormatAccessor {
    @Accessor("format") VertexFormat j35a$getFormat();
}
