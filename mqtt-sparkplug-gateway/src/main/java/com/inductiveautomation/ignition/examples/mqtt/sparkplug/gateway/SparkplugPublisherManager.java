package com.inductiveautomation.ignition.examples.mqtt.sparkplug.gateway;

import com.inductiveautomation.ignition.examples.mqtt.common.model.ConnectionState;
import com.inductiveautomation.ignition.examples.mqtt.common.model.MqttBrokerConfig;
import com.inductiveautomation.ignition.examples.mqtt.common.tls.MqttConnectionOptionsFactory;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.*;

import static com.inductiveautomation.ignition.examples.mqtt.common.MqttModuleConstants.*;

public class SparkplugPublisherManager {
    private static final Logger logger = LoggerFactory.getLogger(SparkplugPublisherManager.class);
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "Sparkplug-Session");
        thread.setDaemon(true);
        return thread;
    });

    interface Session {
        void configureWill(MqttConnectOptions options);
        void restore() throws MqttException;
        void onCommand(String topic, byte[] payload) throws MqttException;
    }

    private volatile MqttClient client;
    private volatile ConnectionState state = ConnectionState.DISCONNECTED;
    private MqttBrokerConfig config;
    private Session session;
    private int attempts;
    private ScheduledFuture<?> retry;

    public synchronized void connect(MqttBrokerConfig config, Session session) {
        this.config = config;
        this.session = session;
        doConnect();
    }

    // Session setup and data flushes share this monitor. No data may overtake births.
    private synchronized void doConnect() {
        if (worker.isShutdown()) return;
        retry = null;
        state = ConnectionState.CONNECTING;
        try {
            config.validate();
            MqttConnectOptions options = MqttConnectionOptionsFactory.build(config);
            session.configureWill(options);
            MqttClient next = new MqttClient(config.getEffectiveBrokerUrl(),
                config.getClientId(), new MemoryPersistence());
            client = next;
            next.setCallback(new MqttCallback() {
                @Override
                public void connectionLost(Throwable cause) {
                    dispatch(next, () -> reconnect(cause));
                }

                @Override
                public void messageArrived(String topic, MqttMessage message) {
                    byte[] payload = message.getPayload();
                    dispatch(next, () -> {
                        try {
                            session.onCommand(topic, payload);
                        } catch (MqttException e) {
                            reconnect(e);
                        }
                    });
                }

                @Override
                public void deliveryComplete(IMqttDeliveryToken token) {}
            });
            next.connect(options);
            restoreSession();
        } catch (IllegalArgumentException e) {
            closeClient();
            state = ConnectionState.ERROR;
            logger.error("Invalid Sparkplug MQTT configuration", e);
        } catch (MqttException | RuntimeException e) {
            reconnect(e);
        }
    }

    // Paho callbacks must return before we perform blocking MQTT operations.
    private void dispatch(MqttClient source, Runnable task) {
        try {
            worker.execute(() -> {
                synchronized (this) {
                    if (client == source && !worker.isShutdown()) task.run();
                }
            });
        } catch (RejectedExecutionException ignored) {
            // An in-flight callback raced shutdown.
        }
    }

    synchronized void restoreSession() {
        if (client == null) return;
        try {
            session.restore();
            state = ConnectionState.CONNECTED;
            attempts = 0;
            logger.info("Sparkplug session ready for {}", config.getClientId());
        } catch (MqttException | RuntimeException e) {
            reconnect(e);
        }
    }

    private void reconnect(Throwable failure) {
        if (worker.isShutdown() || retry != null) return;
        state = ConnectionState.RECONNECTING;
        closeClient();
        int seconds = config.getSlowReconnectIntervalSeconds();
        long delay = ++attempts > MAX_RECONNECT_ATTEMPTS
            ? TimeUnit.SECONDS.toMillis(seconds > 0 ? seconds : DEFAULT_SLOW_RECONNECT_INTERVAL_SECONDS)
            : Math.min(MAX_RECONNECT_DELAY, INITIAL_RECONNECT_DELAY * (1L << (attempts - 1)));
        logger.warn("Sparkplug session lost for {}, retrying in {} ms: {}",
            config.getClientId(), delay, failure.toString());
        retry = worker.schedule(this::doConnect, delay, TimeUnit.MILLISECONDS);
    }

    void subscribe(String topic, int qos) throws MqttException {
        client.subscribe(topic, qos);
    }

    void publishRequired(String topic, byte[] payload, int qos, boolean retained) throws MqttException {
        client.publish(topic, payload, qos, retained);
    }

    public synchronized boolean publish(String topic, byte[] payload, int qos, boolean retained) {
        if (!isConnected()) return false;
        try {
            publishRequired(topic, payload, qos, retained);
            return true;
        } catch (MqttException e) {
            logger.warn("Failed to publish Sparkplug message to {}: {}", topic, e.getMessage());
            return false;
        }
    }

    public boolean isConnected() {
        MqttClient current = client;
        return state == ConnectionState.CONNECTED && current != null && current.isConnected();
    }

    public ConnectionState getConnectionState() {
        return state;
    }

    private void closeClient() {
        MqttClient old = client;
        client = null;
        if (old == null) return;
        try {
            if (old.isConnected()) old.disconnect();
        } catch (MqttException e) {
            logger.warn("Failed to disconnect Sparkplug client", e);
        } finally {
            try {
                old.close(true);
            } catch (MqttException e) {
                logger.warn("Failed to close Sparkplug client", e);
            }
        }
    }

    public synchronized void disconnect() {
        state = ConnectionState.DISCONNECTED;
        if (retry != null) retry.cancel(false);
        worker.shutdown();
        closeClient();
    }
}
