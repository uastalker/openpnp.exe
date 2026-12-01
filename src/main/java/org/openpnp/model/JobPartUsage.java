package org.openpnp.model;

import java.util.HashSet;
import java.util.Set;

/**
 * Parts the current job will actually place: enabled placements on enabled boards.
 * Every feeder loaded with one of these parts is a feeder for the job, including a spare tape.
 */
public final class JobPartUsage {
    private JobPartUsage() {
    }

    public static Set<String> enabledPlacementPartIds(Job job) {
        Set<String> partIds = new HashSet<>();
        if (job == null) {
            return partIds;
        }
        for (BoardLocation boardLocation : job.getBoardLocations()) {
            if (boardLocation.getBoard() == null || !boardLocation.isEnabled()) {
                continue;
            }
            for (Placement placement : boardLocation.getBoard().getPlacements()) {
                if (placement.getType() != Placement.Type.Placement) {
                    continue;
                }
                if (!placement.isEnabled()) {
                    continue;
                }
                Part part = placement.getPart();
                if (part != null && part.getId() != null) {
                    partIds.add(part.getId());
                }
            }
        }
        return partIds;
    }

    public static boolean usesPart(Job job, String partId) {
        if (partId == null) {
            return false;
        }
        return enabledPlacementPartIds(job).contains(partId);
    }
}
