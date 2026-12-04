package com.pb.tahoe.ExternalWorkers;

import com.pb.tahoe.util.HouseholdArrayManager;
import com.pb.tahoe.util.ZonalDataManager;
import com.pb.tahoe.structures.Household;
import com.pb.tahoe.structures.Tour;
import com.pb.tahoe.structures.TourType;
import com.pb.common.datafile.TableDataSet;
import com.pb.common.datafile.CSVFileReader;
import com.pb.common.util.SeededRandom;
import com.pb.common.util.ResourceUtil;
import org.apache.log4j.Logger;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.ResourceBundle;
import java.io.File;
import java.io.IOException;

/**
 * User: Chris
 * Date: Mar 6, 2007 - 5:10:14 PM
 */
public class ExternalWorkerSynthesizer {

    static Logger logger = Logger.getLogger(ExternalWorkerSynthesizer.class);

    private ResourceBundle rb = ResourceUtil.getResourceBundle("tahoe");

    HouseholdArrayManager ham;
    ZonalDataManager zdm = ZonalDataManager.getInstance();

    private int externalWorkers = 0;

    public ExternalWorkerSynthesizer(HouseholdArrayManager ham) {
        this.ham = ham;
    }

    public TableDataSet buildExternalWorkersPop() {
        HashMap<Integer,Integer> employmentToFill = getZonalEmploymentToFill();
        //set number of external workers in zonal data
        float[][] externalWorkersData = new float[externalWorkers][2];
        int counter = 0;
        for (Integer i : employmentToFill.keySet()) {
            for (int j = 0; j < employmentToFill.get(i); j++) {
                externalWorkersData[counter][1] = i;
                externalWorkersData[counter++][0] = counter;
            }
        }

        String[] headings = {ExternalWorkerArrayManager.EXTERNAL_WORKER_ID_FIELD,
                ExternalWorkerArrayManager.EXTERNAL_WORKER_WORK_TAZ_FIELD};
        return createWorkerTable(externalWorkersData,headings);
    }

    private HashMap<Integer,Integer> getZonalEmploymentToFill() {
        int target = getExternalWorkerTarget(rb);
        HashMap<Integer,Integer> filledEmployment = new HashMap<Integer,Integer>();
        HashMap<Integer,Integer> employmentToFill = new HashMap<Integer,Integer>();
        int overfilledEmployment = 0;

        //Figure out employment that is filled
        for (Household hh : ham.getHouseholds()) {
            //skip over first "household" or households without mandatory tours
            if (hh==null || hh.getMandatoryTours() == null) continue;
            for (Tour t : hh.getMandatoryTours()) {
                if (t.getTourType() == TourType.WORK) {
                    int dtaz = t.getDestTaz();
                    if (filledEmployment.containsKey(dtaz)) {
                        filledEmployment.put(dtaz,filledEmployment.get(dtaz) + 1);
                    } else {
                        filledEmployment.put(dtaz,1);
                    }
                }
            }
        }

        //Figure out employment to fill, and overfilled employment
        TableDataSet zonalData = zdm.getZonalTableDataSet();
        int[] zones = zonalData.getColumnAsInt(zonalData.getColumnPosition(ZonalDataManager.TAZ));
        for (int i = 1; i < zones.length; i++) {
            //don't do anything with external zones
            if (zones[i] < ZonalDataManager.firstInternalZoneNumber) continue;
            int employment = (int) ZonalDataManager.zonalEmployment[zones[i]];
            if (employment > 0) {
                if (filledEmployment.containsKey(zones[i])) {
                    int femployment = filledEmployment.get(zones[i]);
                    if (employment > femployment) {
                        employmentToFill.put(zones[i],employment - femployment);
                    } else {
                        overfilledEmployment += femployment - employment;
                    }
                } else {
                    employmentToFill.put(zones[i],employment);
                }
            }
        }

        externalWorkers = sampleExternalWorkers(employmentToFill, overfilledEmployment, target);
        return employmentToFill;
    }

    static int getExternalWorkerTarget(ResourceBundle resources) {
        String socioeconomicFile = ResourceUtil.getProperty(resources, "input.socio.economic.data.file");
        if (socioeconomicFile == null || socioeconomicFile.trim().length() == 0) {
            logger.error("input.socio.economic.data.file is required to locate external_worker_target.csv.");
            throw new IllegalArgumentException("Missing scenario socioeconomic input path.");
        }
        File targetFile = new File(new File(socioeconomicFile).getParentFile(), "external_worker_target.csv");
        return readExternalWorkerTarget(targetFile);
    }

    static int readExternalWorkerTarget(File targetFile) {
        TableDataSet table;
        try {
            table = new CSVFileReader().readFileWithFormats(targetFile, new String[] {"STRING", "STRING"});
        } catch (IOException e) {
            logger.error("Cannot read external-worker target input " + targetFile + ".", e);
            throw new IllegalArgumentException("Cannot read external-worker target input " + targetFile + ".", e);
        }
        if (table.getColumnPosition("item") < 1 || table.getColumnPosition("value") < 1) {
            logger.error(targetFile + " must have item and value columns.");
            throw new IllegalArgumentException("Invalid external-worker target CSV headers.");
        }
        String value = getInputValue(table, targetFile, "total_external_worker_target");
        if (value == null) {
            logger.error(targetFile + " must contain the total_external_worker_target item.");
            throw new IllegalArgumentException("Missing total_external_worker_target item.");
        }
        int target;
        try {
            target = Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            logger.error("total_external_worker_target in " + targetFile
                    + " must be a nonnegative integer; configured value is " + value + ".", e);
            throw new IllegalArgumentException("Invalid total_external_worker_target value.", e);
        }
        if (target < 0) {
            logger.error("total_external_worker_target in " + targetFile
                    + " must be nonnegative; configured value is " + target + ".");
            throw new IllegalArgumentException("total_external_worker_target must be nonnegative.");
        }
        String rateValue = getInputValue(table, targetFile, "external_worker_commute_rate");
        double commuteRate = 1.0;
        if (rateValue == null) {
            logger.warn(targetFile + " does not contain external_worker_commute_rate; using 1.0.");
        } else {
            try {
                commuteRate = Double.parseDouble(rateValue.trim());
            } catch (NumberFormatException e) {
                logger.error("external_worker_commute_rate in " + targetFile
                        + " must be a number between 0 and 1; configured value is " + rateValue + ".", e);
                throw new IllegalArgumentException("Invalid external_worker_commute_rate value.", e);
            }
            if (Double.isNaN(commuteRate) || Double.isInfinite(commuteRate)
                    || commuteRate < 0.0 || commuteRate > 1.0) {
                logger.error("external_worker_commute_rate in " + targetFile
                        + " must be a finite number between 0 and 1; configured value is " + rateValue + ".");
                throw new IllegalArgumentException("external_worker_commute_rate must be between 0 and 1.");
            }
        }
        int commuteTarget = (int) Math.round(target * commuteRate);
        logger.info("External worker target input: total_external_worker_target=" + target
                + ", external_worker_commute_rate=" + commuteRate
                + ", commute-adjusted target=" + commuteTarget + ".");
        return commuteTarget;
    }

    private static String getInputValue(TableDataSet table, File targetFile, String item) {
        String value = null;
        for (int row = 1; row <= table.getRowCount(); row++) {
            if (item.equals(table.getStringValueAt(row, "item").trim())) {
                if (value != null) {
                    logger.error(targetFile + " contains duplicate " + item + " items.");
                    throw new IllegalArgumentException("Duplicate " + item + " item.");
                }
                value = table.getStringValueAt(row, "value");
            }
        }
        return value;
    }

    static int sampleExternalWorkers(HashMap<Integer,Integer> employmentToFill, int overfilledEmployment, int target) {
        ArrayList<Integer> employmentSpots = new ArrayList<Integer>();
        for (Integer i : employmentToFill.keySet()) {
            for (int j = 0; j < employmentToFill.get(i); j++) {
                employmentSpots.add(i);
            }
        }
        int availableSpots = Math.max(0, employmentSpots.size() - overfilledEmployment);
        int workersToSynthesize = Math.min(target, availableSpots);
        if (overfilledEmployment > employmentSpots.size()) {
            logger.warn("Overfilled employment compensation (" + overfilledEmployment
                    + ") exceeds initially available job spots (" + employmentSpots.size()
                    + "); no job spots remain for external workers.");
        }
        if (target > availableSpots) {
            logger.warn("External-worker synthesis target=" + target
                    + " exceeds available job spots after overfilled employment compensation ("
                    + availableSpots + "). Limiting external workers to " + workersToSynthesize + ".");
        }
        logger.info("External worker synthesis: target=" + target
                + ", available job spots after overfilled employment compensation=" + availableSpots
                + ", synthesizing=" + workersToSynthesize + ".");

        // Preserve the existing random-removal procedure for the selected population size.
        int spotsToRemove = employmentSpots.size() - workersToSynthesize;
        for (int i = 0; i < spotsToRemove; i++) {
            //randomly select an employment spot to drop
            int removeZone = employmentSpots.remove((int) Math.floor(SeededRandom.getRandom()*employmentSpots.size()));
            employmentToFill.put(removeZone,employmentToFill.get(removeZone) - 1);
        }

        return employmentSpots.size();
    }

    static TableDataSet createWorkerTable(float[][] data, String[] headings) {
        if (data.length > 0) return TableDataSet.create(data, headings);
        TableDataSet table = new TableDataSet();
        for (String heading : headings) {
            table.appendColumn(new float[0], heading);
        }
        return table;
    }


}
