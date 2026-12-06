package com.pb.tahoe.daily_activity_pattern;

public class DAPDecisionMakingUnit {
    private int outsideRegionWorker;

    public void setOutsideRegionWorker(boolean outside) {
        outsideRegionWorker = outside ? 1 : 0;
    }

    public int getOutsideRegionWorker() {
        return outsideRegionWorker;
    }
}
