package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class PreferencesManager {

    private static final String PREFS_NAME = "sea_battle_prefs";
    private static final String KEY_PLAYER_NAME = "player_name";
    private static final String KEY_PLAYER_TOKEN = "player_token";

    // Флаг для включения мок-клиента - ВКЛЮЧИТЬ ДЛЯ ТЕСТИРОВАНИЯ СЕРВЕРА
    public static final boolean ENABLE_MOCK_CLIENT = true;

    // Для генерации уникальных последовательных имен при массовом тестировании
    private static final AtomicInteger mockClientCounter = new AtomicInteger(1);

    // Глобальная сессия приложения (уникальная для каждого запуска)
    private static String appSessionId = null;

    // Получение уникального ID сессии приложения
    private static String getAppSessionId() {
        if (appSessionId == null) {
            // Генерируем уникальный ID для этого запуска приложения
            appSessionId = UUID.randomUUID().toString().substring(0, 8);

            // Для отладки логируем
            if (ENABLE_MOCK_CLIENT) {
                Gdx.app.log("MockClient", "=== NEW MOCK CLIENT SESSION ===");
                Gdx.app.log("MockClient", "App Session ID: " + appSessionId);
                Gdx.app.log("MockClient", "Process Time: " + System.currentTimeMillis());
            }
        }
        return appSessionId;
    }

    // Генерация случайного имени игрока
    private static String generateRandomPlayerName() {
        String[] firstParts = {
            "Sea", "Ocean", "Wave", "Storm", "Tide", "Sail", "Anchor", "Ship",
            "Captain", "Admiral", "Commodore", "Pirate", "Sailor", "Mariner",
            "Navigator", "Helmsman", "Corsair", "Buccaneer", "Privateer", "Voyager"
        };

        String[] secondParts = {
            "Wolf", "Shark", "Dolphin", "Whale", "Eagle", "Hawk", "Falcon", "Raven",
            "Blade", "Fang", "Claw", "Storm", "Breaker", "Rider", "Hunter", "Seeker",
            "Guard", "Watcher", "Master", "Lord", "King", "Queen", "Prince", "Knight"
        };

        String first = firstParts[(int)(Math.random() * firstParts.length)];
        String second = secondParts[(int)(Math.random() * secondParts.length)];

        // Добавляем случайный номер и ID сессии для уникальности
        int randomNum = 100 + (int)(Math.random() * 900);
        String sessionPart = getAppSessionId().substring(0, 4);

        return first + second + randomNum + "_" + sessionPart;
    }

    // Генерация случайного имени с учетом номера клиента (для массового тестирования)
    private static String generateSequentialPlayerName() {
        int clientNum = mockClientCounter.getAndIncrement();
        String sessionPart = getAppSessionId().substring(0, 4);

        // Чередуем разные префиксы для разнообразия
        String[] prefixes = {"Sailor", "Captain", "Pirate", "Admiral", "Mariner"};
        String prefix = prefixes[clientNum % prefixes.length];

        return prefix + clientNum + "_" + sessionPart;
    }

    // Генерация уникального токена для мок-клиента
    private static String generateMockToken() {
        // Комбинируем: префикс + таймстемп + случайный UUID + номер сессии
        String timestamp = String.valueOf(System.currentTimeMillis() % 1000000);
        String uuidPart = UUID.randomUUID().toString().substring(0, 8);
        String sessionPart = getAppSessionId();

        // Для тестирования важно, чтобы каждый вызов генерировал НОВЫЙ токен
        // Это эмулирует поведение разных клиентских приложений
        return "mock_" + timestamp + "_" + uuidPart + "_" + sessionPart;
    }

    // Основной метод получения имени игрока
    public static String getPlayerName() {
        if (ENABLE_MOCK_CLIENT) {
            // Режим тестирования: генерируем уникальное имя
            // Используем последовательное имя для удобства отладки
            String name = generateSequentialPlayerName();

            // Логируем для отладки
            Gdx.app.log("MockClient", "Generated player name: " + name);

            return name;
        }

        // Нормальный режим: читаем из сохраненных преференсов
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        String savedName = prefs.getString(KEY_PLAYER_NAME, "");

        if (savedName == null || savedName.trim().isEmpty()) {
            // Если имя не сохранено, генерируем и сохраняем
            savedName = "Player_" + (int)(Math.random() * 10000);
            prefs.putString(KEY_PLAYER_NAME, savedName);
            prefs.flush();
        }

        return savedName;
    }

    // Установка имени игрока
    public static void setPlayerName(String name) {
        if (ENABLE_MOCK_CLIENT) {
            // В режиме тестирования просто логируем, но не сохраняем
            Gdx.app.log("MockClient", "Attempted to set player name (ignored in mock mode): " + name);
            return;
        }

        // Нормальный режим: сохраняем в преференсы
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.putString(KEY_PLAYER_NAME, name);
        prefs.flush();
    }

    // Основной метод получения токена игрока
    public static String getPlayerToken() {
        if (ENABLE_MOCK_CLIENT) {
            // ВАЖНО: Для тестирования ВСЕГДА генерируем НОВЫЙ токен при КАЖДОМ вызове
            // Это критично для эмуляции разных клиентов!
            String token = generateMockToken();

            // Логируем для отладки
            Gdx.app.log("MockClient", "Generated player token: " + token);

            return token;
        }

        // Нормальный режим: читаем или генерируем постоянный токен
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        String savedToken = prefs.getString(KEY_PLAYER_TOKEN, "");

        if (savedToken == null || savedToken.trim().isEmpty()) {
            // Генерируем и сохраняем постоянный токен
            savedToken = UUID.randomUUID().toString();
            prefs.putString(KEY_PLAYER_TOKEN, savedToken);
            prefs.flush();

            Gdx.app.log("PreferencesManager", "Generated new persistent token");
        }

        return savedToken;
    }

    // Установка токена игрока
    public static void setPlayerToken(String token) {
        if (ENABLE_MOCK_CLIENT) {
            // В режиме тестирования просто логируем, но не сохраняем
            Gdx.app.log("MockClient", "Attempted to set player token (ignored in mock mode): " +
                (token != null ? token.substring(0, Math.min(20, token.length())) : "null"));
            return;
        }

        // Нормальный режим: сохраняем в преференсы
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.putString(KEY_PLAYER_TOKEN, token);
        prefs.flush();
    }

    // Метод для принудительной генерации нового токена (для тестирования)
    public static String forceNewMockToken() {
        if (!ENABLE_MOCK_CLIENT) {
            Gdx.app.error("MockClient", "Cannot force new token in normal mode!");
            return getPlayerToken();
        }

        // Генерируем и логируем новый токен
        String newToken = generateMockToken();
        Gdx.app.log("MockClient", "FORCED new token: " + newToken);

        return newToken;
    }

    // Метод для принудительной генерации нового имени (для тестирования)
    public static String forceNewMockName() {
        if (!ENABLE_MOCK_CLIENT) {
            Gdx.app.error("MockClient", "Cannot force new name in normal mode!");
            return getPlayerName();
        }

        // Генерируем и логируем новое имя
        String newName = generateSequentialPlayerName();
        Gdx.app.log("MockClient", "FORCED new name: " + newName);

        return newName;
    }

    // Метод для получения информации о текущей сессии (для отладки)
    public static String getSessionInfo() {
        StringBuilder info = new StringBuilder();

        if (ENABLE_MOCK_CLIENT) {
            info.append("=== MOCK CLIENT MODE ===\n");
            info.append("App Session ID: ").append(getAppSessionId()).append("\n");
            info.append("Client Counter: ").append(mockClientCounter.get()).append("\n");
            info.append("Current Name: ").append(getPlayerName()).append("\n");
            info.append("Current Token: ").append(getPlayerToken()).append("\n");
        } else {
            info.append("=== NORMAL MODE ===\n");
            Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
            info.append("Saved Name: ").append(prefs.getString(KEY_PLAYER_NAME, "[empty]")).append("\n");
            info.append("Saved Token: ").append(prefs.getString(KEY_PLAYER_TOKEN, "[empty]")).append("\n");
        }

        return info.toString();
    }

    // Очистка всех данных
    public static void clearAllPreferences() {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.clear();
        prefs.flush();

        // Сбрасываем счетчики для тестирования
        mockClientCounter.set(1);
        appSessionId = null;

        Gdx.app.log("PreferencesManager", "All preferences cleared and counters reset");
    }

    // Метод для логирования текущего состояния
    public static void logCurrentState() {
        if (ENABLE_MOCK_CLIENT) {
            Gdx.app.log("MockClient", getSessionInfo());
        } else {
            Gdx.app.log("PreferencesManager", "Normal mode active");
            Gdx.app.log("PreferencesManager", "Player: " + getPlayerName());
        }
    }

    // Вспомогательный метод для проверки режима
    public static boolean isMockMode() {
        return ENABLE_MOCK_CLIENT;
    }

    // Метод для получения только ID сессии (удобно для логирования)
    public static String getSessionId() {
        return getAppSessionId();
    }
}
