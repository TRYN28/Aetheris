package com.aetheris.hybrid.bukkit;

import io.papermc.paper.ServerBuildInfo;
import net.kyori.adventure.key.Key;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;

public class AetherisBuildInfo implements ServerBuildInfo {

    private static final Key BRAND_AETHERIS_ID = Key.key("aetheris", "aetheris");
    private static final Instant BUILD_TIME = Instant.now();

    @Override
    public Key brandId() {
        return BRAND_AETHERIS_ID;
    }

    @Override
    public boolean isBrandCompatible(Key otherBrandId) {
        return BRAND_AETHERIS_ID.equals(otherBrandId) || BRAND_PAPER_ID.equals(otherBrandId);
    }

    @Override
    public String brandName() {
        return "Aetheris";
    }

    @Override
    public String minecraftVersionId() {
        return "26.3";
    }

    @Override
    public String minecraftVersionName() {
        return "26.3";
    }

    @Override
    public OptionalInt buildNumber() {
        return OptionalInt.of(1);
    }

    @Override
    public Instant buildTime() {
        return BUILD_TIME;
    }

    @Override
    public Optional<String> gitBranch() {
        return Optional.of("main");
    }

    @Override
    public Optional<String> gitCommit() {
        return Optional.empty();
    }

    @Override
    public String asString(StringRepresentation representation) {
        return switch (representation) {
            case VERSION_SIMPLE -> "1.0.0-26.3";
            case VERSION_FULL -> "Aetheris 1.0.0 (MC: 26.3)";
        };
    }
}
