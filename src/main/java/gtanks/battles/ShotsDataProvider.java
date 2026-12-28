/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles;

import gtanks.utils.ResourceUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Единый источник данных для команды init_shots_data.
 * Контент лежит в data/json/initShotsData.json — это контракт клиента,
 * менять значения нужно синхронно с клиентом.
 */
public final class ShotsDataProvider {
    private static final String DATA = load();

    private ShotsDataProvider() {
    }

    public static String get() {
        return DATA;
    }

    private static String load() {
        try {
            return new String(Files.readAllBytes(Paths.get(ResourceUtils.data("json/initShotsData.json"))), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            e.printStackTrace();
            return "{\"weapons\":[]}";
        }
    }
}
