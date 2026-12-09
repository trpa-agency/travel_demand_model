package com.pb.tahoe.util;

import com.pb.common.util.SeededRandom;
import java.util.ResourceBundle;
import org.apache.log4j.Logger;

public final class ModelRandomSeed {
    private static final Logger logger = Logger.getLogger(ModelRandomSeed.class);

    private ModelRandomSeed() { }

    public static int readSeed(ResourceBundle resources) {
        if (!resources.containsKey("random.seed")) {
            logger.warn("random.seed is missing; using the legacy seed 2002.");
            return 2002;
        }
        String value = resources.getString("random.seed").trim();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            logger.error("random.seed must be a 32-bit integer: " + value, e);
            throw new IllegalArgumentException("Invalid random.seed: " + value, e);
        }
    }

    public static int initialize(ResourceBundle resources) {
        int seed = readSeed(resources);
        SeededRandom.setSeed(seed);
        logger.info("Model random seed: " + seed);
        return seed;
    }
}
