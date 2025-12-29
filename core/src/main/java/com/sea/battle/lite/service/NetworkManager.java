package com.sea.battle.lite.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class NetworkManager {

    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR,
        RECONNECTING
    }

    public interface NetworkCallback {
        void onSuccess(String response);
        void onError(String error);
        void onStatusUpdate(String status);
    }

    private static ExecutorService executor;
    private static ConnectionState connectionState = ConnectionState.DISCONNECTED;
    private static String statusMessage = "";
    private static String serverResponse = "";
    private static String playerName = "";

    // Инициализация с защитой от повторной инициализации
    public static synchronized void initialize(String playerName) {
        if (executor == null || executor.isTerminated() || executor.isShutdown()) {
            executor = Executors.newSingleThreadExecutor();
            System.out.println("NetworkManager initialized with new executor");
        }
        NetworkManager.playerName = playerName;
        System.out.println("NetworkManager initialized for player: " + playerName);
    }

    public static synchronized boolean isInitialized() {
        return executor != null && !executor.isTerminated() && !executor.isShutdown();
    }

    public static void connect(final NetworkCallback callback) {
        if (!isInitialized()) {
            System.err.println("NetworkManager not initialized!");
            if (callback != null) {
                callback.onError("NetworkManager not initialized");
            }
            return;
        }

        setStaticConnectionState(ConnectionState.CONNECTING);
        setStaticStatusMessage("Connecting to server...");

        Future<?> future = executor.submit(() -> {
            try {
                Thread.sleep(1000);

                // Симуляция подключения
                if (Math.random() > 0.2) { // 80% успех
                    setStaticConnectionState(ConnectionState.CONNECTED);
                    setStaticStatusMessage("Connected to server");
                    setStaticServerResponse("Welcome, " + playerName);
                    if (callback != null) {
                        callback.onSuccess("Connected successfully");
                    }
                } else {
                    setStaticConnectionState(ConnectionState.ERROR);
                    setStaticStatusMessage("Connection failed");
                    if (callback != null) {
                        callback.onError("Connection timeout");
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                setStaticConnectionState(ConnectionState.ERROR);
                setStaticStatusMessage("Connection interrupted");
                if (callback != null) {
                    callback.onError("Connection interrupted");
                }
            }
        });
    }

    public static void disconnect() {
        setStaticConnectionState(ConnectionState.DISCONNECTED);
        setStaticStatusMessage("Disconnected");
        setStaticServerResponse("");
        System.out.println("NetworkManager: Disconnected");
    }

    public static void reconnect(NetworkCallback callback) {
        disconnect();
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        connect(callback);
    }

    public static void findGame(int timeout, NetworkCallback callback) {
        if (!isInitialized() || connectionState != ConnectionState.CONNECTED) {
            if (callback != null) {
                callback.onError("Not connected");
            }
            return;
        }

        executor.submit(() -> {
            try {
                Thread.sleep(2000);
                setStaticServerResponse("Game found! Waiting for opponent...");
                if (callback != null) {
                    callback.onSuccess("Game found");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (callback != null) {
                    callback.onError("Search interrupted");
                }
            }
        });
    }

    public static void sendAttack(int x, int y, NetworkCallback callback) {
        if (!isInitialized() || connectionState != ConnectionState.CONNECTED) {
            if (callback != null) {
                callback.onError("Not connected");
            }
            return;
        }

        executor.submit(() -> {
            try {
                Thread.sleep(500);
                String response = String.format("Attack at (%d, %d) - %s",
                    x, y,
                    Math.random() > 0.5 ? "HIT" : "MISS");
                setStaticServerResponse(response);
                if (callback != null) {
                    callback.onSuccess(response);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (callback != null) {
                    callback.onError("Attack failed");
                }
            }
        });
    }

    // Graceful shutdown - вызывать только при выходе из приложения
    public static synchronized void shutdown() {
        if (executor != null && !executor.isTerminated()) {
            System.out.println("Shutting down NetworkManager...");
            executor.shutdownNow();
            try {
                if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                    System.err.println("NetworkManager shutdown timeout");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.err.println("NetworkManager shutdown interrupted");
            }
            executor = null;
        }

        connectionState = ConnectionState.DISCONNECTED;
        statusMessage = "";
        serverResponse = "";
        playerName = "";
        System.out.println("NetworkManager shutdown complete");
    }

    // Статические методы для доступа к состоянию
    public static ConnectionState getStaticConnectionState() {
        return connectionState;
    }

    public static void setStaticConnectionState(ConnectionState state) {
        connectionState = state;
    }

    public static String getStaticStatusMessage() {
        return statusMessage;
    }

    public static void setStaticStatusMessage(String message) {
        statusMessage = message;
    }

    public static String getStaticServerResponse() {
        return serverResponse;
    }

    public static void setStaticServerResponse(String response) {
        serverResponse = response;
    }

    public static String getPlayerName() {
        return playerName;
    }
}
