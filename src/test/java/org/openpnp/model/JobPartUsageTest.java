package org.openpnp.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.common.io.Files;

public class JobPartUsageTest {
    @BeforeEach
    public void setUp() throws Exception {
        File workingDirectory = new File(Files.createTempDir(), ".openpnp");
        Configuration.initialize(workingDirectory);
        Configuration.get().load();
    }

    @Test
    public void enabledPlacementsOnEnabledBoards() {
        Job job = new Job();
        job.addBoardOrPanelLocation(board("A", true, "B", false, "C", Placement.Type.Fiducial));
        job.addBoardOrPanelLocation(board("D", true));
        job.getBoardLocations().get(1).setLocallyEnabled(false);

        Set<String> partIds = JobPartUsage.enabledPlacementPartIds(job);
        assertEquals(1, partIds.size());
        assertTrue(partIds.contains("A"));
        assertTrue(JobPartUsage.usesPart(job, "A"));
        assertFalse(JobPartUsage.usesPart(job, "B"));
        assertFalse(JobPartUsage.usesPart(job, "C"));
        assertFalse(JobPartUsage.usesPart(job, "D"));
        assertFalse(JobPartUsage.usesPart(job, null));
    }

    @Test
    public void boardInsideAnEnabledPanelIsIncluded() {
        Job job = new Job();
        PanelLocation panelLocation = new PanelLocation(new Panel());
        BoardLocation nested = board("E", true);
        panelLocation.addChild(nested);
        job.addBoardOrPanelLocation(panelLocation);

        assertTrue(JobPartUsage.usesPart(job, "E"));

        panelLocation.setLocallyEnabled(false);
        assertFalse(JobPartUsage.usesPart(job, "E"));
    }

    @Test
    public void nullJobUsesNoParts() {
        assertTrue(JobPartUsage.enabledPlacementPartIds(null).isEmpty());
        assertFalse(JobPartUsage.usesPart(null, "A"));
    }

    private static BoardLocation board(String firstPartId, boolean firstEnabled, Object... more) {
        Board board = new Board();
        addPlacement(board, firstPartId, firstEnabled, Placement.Type.Placement);
        for (int i = 0; i < more.length; ) {
            String partId = (String) more[i];
            i++;
            Object flag = more[i];
            i++;
            if (flag instanceof Placement.Type) {
                addPlacement(board, partId, true, (Placement.Type) flag);
            }
            else {
                addPlacement(board, partId, (Boolean) flag, Placement.Type.Placement);
            }
        }
        BoardLocation location = new BoardLocation();
        location.setBoard(board);
        return location;
    }

    private static void addPlacement(Board board, String partId, boolean enabled, Placement.Type type) {
        Placement placement = new Placement(partId + "-placement");
        placement.setPart(new Part(partId));
        placement.setEnabled(enabled);
        placement.setType(type);
        board.addPlacement(placement);
    }
}
