package com.pb.tahoe.out_of_region_worker;

import com.pb.common.datafile.CSVFileReader;
import com.pb.common.datafile.TableDataSet;
import com.pb.common.util.ResourceUtil;
import com.pb.common.util.SeededRandom;
import com.pb.tahoe.structures.PersonType;
import com.pb.tahoe.util.DataWriter;
import org.apache.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.util.ResourceBundle;

public class OutOfRegionWorkerModel {
    public static final String SHARE_PROPERTY = "shr.wrkrs.wo.regional.wrk.location";
    public static final String PERSON_FIELD = "outside_region_worker";
    public static final String FULL_TIME_COUNT = "outside_region_workers_f";
    public static final String PART_TIME_COUNT = "outside_region_workers_p";
    public static final String PATTERN_COUNT_PREFIX = "outside_region_pattern_";
    private static final Logger logger = Logger.getLogger(OutOfRegionWorkerModel.class);

    private final ResourceBundle resources;

    public OutOfRegionWorkerModel(ResourceBundle resources) {
        this.resources = resources;
    }

    public void runModel() {
        double share = readShare(resources);
        File input = new File(resources.getString("auto.ownership.output.file"));
        TableDataSet households;
        try {
            households = new CSVFileReader().readFile(input);
        } catch (IOException e) {
            logger.error("Cannot read out-of-region worker input " + input + ".", e);
            throw new IllegalArgumentException("Cannot read out-of-region worker input.", e);
        }
        tagWorkers(households, share);
        DataWriter.getInstance().writeAOFile(households);
    }

    public static double readShare(ResourceBundle resources) {
        String configured = ResourceUtil.getProperty(resources, SHARE_PROPERTY);
        if (configured == null || configured.trim().length() == 0) {
            logger.error(SHARE_PROPERTY + " is required for the out-of-region worker model.");
            throw new IllegalArgumentException("Missing " + SHARE_PROPERTY + ".");
        }
        double share;
        try {
            share = Double.parseDouble(configured.trim());
        } catch (NumberFormatException e) {
            logger.error(SHARE_PROPERTY + " must be a number between 0 and 1: " + configured + ".", e);
            throw new IllegalArgumentException("Invalid " + SHARE_PROPERTY + ".", e);
        }
        validateShare(share);
        return share;
    }

    private static void validateShare(double share) {
        if (Double.isNaN(share) || Double.isInfinite(share) || share < 0.0 || share > 1.0) {
            logger.error(SHARE_PROPERTY + " must be finite and between 0 and 1: " + share + ".");
            throw new IllegalArgumentException(SHARE_PROPERTY + " must be between 0 and 1.");
        }
    }

    static void tagWorkers(TableDataSet households, double share) {
        validateShare(share);
        int rows = households.getRowCount();
        int[] fullTime = new int[rows];
        int[] partTime = new int[rows];
        float[] outsideFullTime = new float[rows];
        float[] outsidePartTime = new float[rows];
        long total = 0;
        for (int row = 1; row <= rows; row++) {
            fullTime[row - 1] = workerCount(households, row, DataWriter.WORKERS_F_FIELD);
            partTime[row - 1] = workerCount(households, row, DataWriter.WORKERS_P_FIELD);
            total += (long) fullTime[row - 1] + partTime[row - 1];
        }
        if (total > Integer.MAX_VALUE) {
            logger.error("Out-of-region worker population exceeds the supported integer count: " + total + ".");
            throw new IllegalArgumentException("Too many workers for out-of-region worker sampling.");
        }
        int target = (int) Math.round(share * total);
        if (target == total) {
            for (int row = 0; row < rows; row++) {
                outsideFullTime[row] = fullTime[row];
                outsidePartTime[row] = partTime[row];
            }
        } else if (target > 0) {
            int[] householdRows = new int[(int) total];
            boolean[] isPartTime = new boolean[(int) total];
            int worker = 0;
            for (int row = 0; row < rows; row++) {
                for (int n = 0; n < fullTime[row]; n++) householdRows[worker++] = row;
                for (int n = 0; n < partTime[row]; n++) {
                    householdRows[worker] = row;
                    isPartTime[worker++] = true;
                }
            }
            // Partial Fisher-Yates sampling without replacement across FT and PT workers.
            for (int selected = 0; selected < target; selected++) {
                int choice = selected + (int) (SeededRandom.getRandom() * (total - selected));
                int row = householdRows[choice];
                boolean part = isPartTime[choice];
                householdRows[choice] = householdRows[selected];
                isPartTime[choice] = isPartTime[selected];
                if (part) outsidePartTime[row]++;
                else outsideFullTime[row]++;
            }
        }
        setColumn(households, FULL_TIME_COUNT, outsideFullTime);
        setColumn(households, PART_TIME_COUNT, outsidePartTime);
        logger.info("Out of region worker model: share=" + share + ", eligible workers=" + total
                + ", tagged=" + target + ", full-time="
                + (int) households.getColumnTotal(households.getColumnPosition(FULL_TIME_COUNT))
                + ", part-time=" + (int) households.getColumnTotal(households.getColumnPosition(PART_TIME_COUNT)) + ".");
    }

    private static int workerCount(TableDataSet households, int row, String column) {
        if (households.getColumnPosition(column) < 1) {
            logger.error("Out-of-region worker input is missing " + column + ".");
            throw new IllegalArgumentException("Missing worker count column " + column + ".");
        }
        float value = households.getValueAt(row, column);
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0
                || (double) value > Integer.MAX_VALUE || value != Math.floor(value)) {
            logger.error("Invalid " + column + " count in household row " + row + ": " + value + ".");
            throw new IllegalArgumentException("Worker counts must be nonnegative integers.");
        }
        return (int) value;
    }

    private static void setColumn(TableDataSet table, String name, float[] values) {
        if (table.getColumnPosition(name) < 1) table.appendColumn(values, name);
        else {
            for (int row = 1; row <= table.getRowCount(); row++) table.setValueAt(row, name, values[row - 1]);
        }
    }

    public static String workerCountColumn(String personType) {
        if (PersonType.FULL_TIME.equals(personType)) return FULL_TIME_COUNT;
        if (PersonType.PART_TIME.equals(personType)) return PART_TIME_COUNT;
        return null;
    }

    public static String patternCountColumn(String patternColumn) {
        return PATTERN_COUNT_PREFIX + patternColumn;
    }
}
