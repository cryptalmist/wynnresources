package com.crypt.wynnresources;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AutoApply {
    public static final String MOD_ID = "wynnresources";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static AutoApplyConfig config;
    private static PackState state;
    private static AutoApplyService service;

    private AutoApply() {}

    public static synchronized void init() {
        if (service != null) return;

        config = AutoApplyConfig.load();
        state = PackState.load();
        service = new AutoApplyService(config, state);

        LOGGER.info(
                "[wynnresources] Loaded (enabled={}, autoApply={}, checkForUpdates={})",
                config.enabled,
                config.autoApply,
                config.checkForUpdates);
    }

    public static synchronized AutoApplyService service() {
        if (service == null) init();
        return service;
    }

    public static AutoApplyConfig config() {
        service();
        return config;
    }

    public static PackState state() {
        service();
        return state;
    }
}
