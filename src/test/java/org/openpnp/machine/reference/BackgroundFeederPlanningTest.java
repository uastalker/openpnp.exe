package org.openpnp.machine.reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpnp.machine.reference.ReferencePnpJobProcessor.SimplePnpJobPlanner;
import org.openpnp.model.Board;
import org.openpnp.model.BoardLocation;
import org.openpnp.model.Configuration;
import org.openpnp.model.LengthUnit;
import org.openpnp.model.Location;
import org.openpnp.model.Part;
import org.openpnp.model.Placement;
import org.openpnp.spi.Feeder;
import org.openpnp.spi.Head;
import org.openpnp.spi.Machine;
import org.openpnp.spi.Nozzle;
import org.openpnp.spi.NozzleTip;
import org.openpnp.spi.PnpJobPlanner.PlannedPlacement;
import org.openpnp.spi.PnpJobProcessor.JobPlacement;
import org.openpnp.spi.PnpJobProcessor.JobPlacement.Status;

import com.google.common.io.Files;

public class BackgroundFeederPlanningTest {
    private Machine machine;
    private NozzleTip tip;

    @BeforeEach
    public void setUp() throws Exception {
        File workingDirectory = new File(Files.createTempDir(), ".openpnp");
        Configuration.initialize(workingDirectory);
        Configuration.get().load();
        machine = Configuration.get().getMachine();
        tip = mock(NozzleTip.class);
        when(tip.getName()).thenReturn("NT1");
    }

    @Test
    public void optionDefaultsToOn() throws Exception {
        assertTrue(new ReferencePnpJobProcessor().isSeparateBackgroundFeederPicks());
        String xml = "<reference-pnp-job-processor/>";
        ReferencePnpJobProcessor loaded = Configuration.createSerializer()
                .read(ReferencePnpJobProcessor.class, xml);
        assertTrue(loaded.isSeparateBackgroundFeederPicks());

        String disabled = "<reference-pnp-job-processor separate-background-feeder-picks=\"false\"/>";
        ReferencePnpJobProcessor off = Configuration.createSerializer()
                .read(ReferencePnpJobProcessor.class, disabled);
        assertFalse(off.isSeparateBackgroundFeederPicks());
    }

    @Test
    public void secondNozzleTakesAnotherFeederWhenTheFirstFeedsInTheBackground() throws Exception {
        Part partA = part("A");
        Part partB = part("B");
        stubFeeder(partA, "F-A", true);
        stubFeeder(partB, "F-B", true);
        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));
        placements.add(placement("B1", partB));

        List<PlannedPlacement> planned = plan(twoNozzles(), placements, true);

        assertEquals(2, planned.size());
        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
        assertEquals("B1", planned.get(1).jobPlacement.getPlacement().getId());
        assertEquals("A2", placements.get(0).getPlacement().getId());
    }

    @Test
    public void optionOffKeepsBothPicksOnTheSameFeeder() throws Exception {
        Part partA = part("A");
        Part partB = part("B");
        stubFeeder(partA, "F-A", true);
        stubFeeder(partB, "F-B", true);
        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));
        placements.add(placement("B1", partB));

        List<PlannedPlacement> planned = plan(twoNozzles(), placements, false);

        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
        assertEquals("A2", planned.get(1).jobPlacement.getPlacement().getId());
    }

    @Test
    public void sameFeederIsUsedWhenNoOtherPartFits() throws Exception {
        Part partA = part("A");
        stubFeeder(partA, "F-A", true);
        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));

        List<PlannedPlacement> planned = plan(twoNozzles(), placements, true);

        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
        assertEquals("A2", planned.get(1).jobPlacement.getPlacement().getId());
    }

    @Test
    public void feederThatDoesNotBackgroundFeedStillSuppliesBothNozzles() throws Exception {
        Part partA = part("A");
        Part partB = part("B");
        stubFeeder(partA, "F-A", false);
        stubFeeder(partB, "F-B", false);
        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));
        placements.add(placement("B1", partB));

        List<PlannedPlacement> planned = plan(twoNozzles(), placements, true);

        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
        assertEquals("A2", planned.get(1).jobPlacement.getPlacement().getId());
    }

    @Test
    public void oneNozzleIsUnchanged() throws Exception {
        Part partA = part("A");
        Part partB = part("B");
        stubFeeder(partA, "F-A", true);
        stubFeeder(partB, "F-B", true);
        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));
        placements.add(placement("B1", partB));
        Nozzle nozzle = nozzle("N1", tip);

        List<PlannedPlacement> planned = plan(Collections.singletonList(nozzle), placements, true);

        assertEquals(1, planned.size());
        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
    }

    @Test
    public void tipChangeStillPrefersAFreeBackgroundFeeder() throws Exception {
        NozzleTip otherTip = mock(NozzleTip.class);
        when(otherTip.getName()).thenReturn("NT2");
        Part partA = part("A", tip, otherTip);
        Part partB = part("B", tip, otherTip);
        stubFeeder(partA, "F-A", true);
        stubFeeder(partB, "F-B", true);

        Nozzle first = nozzle("N1", tip);
        Nozzle second = nozzle("N2", null);
        when(second.getCompatibleNozzleTips()).thenReturn(Collections.singleton(otherTip));

        List<JobPlacement> placements = new ArrayList<>();
        placements.add(placement("A1", partA));
        placements.add(placement("A2", partA));
        placements.add(placement("B1", partB));

        SimplePnpJobPlanner planner = new SimplePnpJobPlanner();
        planner.setSeparateBackgroundFeederPicks(true);
        List<PlannedPlacement> planned = planner.plan(head(first, second), placements,
                new ArrayList<>(Arrays.asList(tip, otherTip)));

        assertEquals(2, planned.size());
        assertEquals("A1", planned.get(0).jobPlacement.getPlacement().getId());
        assertEquals("B1", planned.get(1).jobPlacement.getPlacement().getId());
        assertEquals(otherTip, planned.get(1).nozzleTip);
    }

    @Test
    public void consecutivePicksFromOneBackgroundFeederAreSplit() {
        Feeder feederA = backgroundFeeder("F-A", true);
        Feeder feederB = backgroundFeeder("F-B", true);
        Nozzle n1 = nozzle("N1", tip);
        Nozzle n2 = nozzle("N2", tip);
        Nozzle n3 = nozzle("N3", tip);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(assigned(n1, feederA, "A1"));
        planned.add(assigned(n2, feederA, "A2"));
        planned.add(assigned(n3, feederB, "B1"));

        new SimplePnpJobPlanner().separateConsecutiveBackgroundFeederPicks(planned);

        assertEquals("A1", idOf(planned.get(0)));
        assertEquals("B1", idOf(planned.get(1)));
        assertEquals("A2", idOf(planned.get(2)));
    }

    @Test
    public void separatorAlreadyVisitedIsMovedBetweenThePair() {
        Feeder feederA = backgroundFeeder("F-A", true);
        Feeder feederB = backgroundFeeder("F-B", true);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(assigned(nozzle("N1", tip), feederB, "B1"));
        planned.add(assigned(nozzle("N2", tip), feederA, "A1"));
        planned.add(assigned(nozzle("N3", tip), feederA, "A2"));

        new SimplePnpJobPlanner().separateConsecutiveBackgroundFeederPicks(planned);

        assertEquals("A1", idOf(planned.get(0)));
        assertEquals("B1", idOf(planned.get(1)));
        assertEquals("A2", idOf(planned.get(2)));
    }

    @Test
    public void oneSeparatorSplitsOnlyOneAdjacentPair() {
        Feeder feederA = backgroundFeeder("F-A", true);
        Feeder feederB = backgroundFeeder("F-B", true);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(assigned(nozzle("N1", tip), feederA, "A1"));
        planned.add(assigned(nozzle("N2", tip), feederA, "A2"));
        planned.add(assigned(nozzle("N3", tip), feederA, "A3"));
        planned.add(assigned(nozzle("N4", tip), feederB, "B1"));

        new SimplePnpJobPlanner().separateConsecutiveBackgroundFeederPicks(planned);

        assertEquals("A1", idOf(planned.get(0)));
        assertEquals("B1", idOf(planned.get(1)));
        assertEquals("A2", idOf(planned.get(2)));
        assertEquals("A3", idOf(planned.get(3)));
    }

    @Test
    public void feederThatDoesNotBackgroundFeedIsNotReordered() {
        Feeder strip = backgroundFeeder("STRIP", false);
        Feeder other = backgroundFeeder("OTHER", false);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(assigned(nozzle("N1", tip), strip, "S1"));
        planned.add(assigned(nozzle("N2", tip), strip, "S2"));
        planned.add(assigned(nozzle("N3", tip), other, "O1"));

        new SimplePnpJobPlanner().separateConsecutiveBackgroundFeederPicks(planned);

        assertEquals("S1", idOf(planned.get(0)));
        assertEquals("S2", idOf(planned.get(1)));
        assertEquals("O1", idOf(planned.get(2)));
    }

    @Test
    public void busyFeederIsPickedAfterAFreeOne() {
        Feeder busy = backgroundFeeder("F-BUSY", true);
        Feeder free = backgroundFeeder("F-FREE", true);
        when(busy.isFeedInProgress()).thenReturn(true);
        PlannedPlacement busyPick = assigned(nozzle("N1", tip), busy, "A1");
        PlannedPlacement freePick = assigned(nozzle("N2", tip), free, "B1");
        busyPick.jobPlacement.setStatus(Status.Processing);
        freePick.jobPlacement.setStatus(Status.Processing);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(busyPick);
        planned.add(freePick);

        boolean changed = ReferencePnpJobProcessor.deferPickFromBusyFeeder(planned, new HashSet<>());

        assertTrue(changed);
        assertEquals("B1", idOf(planned.get(0)));
        assertEquals("A1", idOf(planned.get(1)));
    }

    @Test
    public void busyFeederIsNotDeferredWhenTheOtherPickUsesItToo() {
        Feeder busy = backgroundFeeder("F-BUSY", true);
        when(busy.isFeedInProgress()).thenReturn(true);
        PlannedPlacement first = assigned(nozzle("N1", tip), busy, "A1");
        PlannedPlacement second = assigned(nozzle("N2", tip), busy, "A2");
        first.jobPlacement.setStatus(Status.Processing);
        second.jobPlacement.setStatus(Status.Processing);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(first);
        planned.add(second);

        boolean changed = ReferencePnpJobProcessor.deferPickFromBusyFeeder(planned, new HashSet<>());

        assertFalse(changed);
        assertEquals("A1", idOf(planned.get(0)));
        assertEquals("A2", idOf(planned.get(1)));
    }

    @Test
    public void idleFeederIsNotReordered() {
        Feeder feederA = backgroundFeeder("F-A", true);
        Feeder feederB = backgroundFeeder("F-B", true);
        PlannedPlacement first = assigned(nozzle("N1", tip), feederA, "A1");
        PlannedPlacement second = assigned(nozzle("N2", tip), feederB, "B1");
        first.jobPlacement.setStatus(Status.Processing);
        second.jobPlacement.setStatus(Status.Processing);
        List<PlannedPlacement> planned = new ArrayList<>();
        planned.add(first);
        planned.add(second);

        boolean changed = ReferencePnpJobProcessor.deferPickFromBusyFeeder(planned, new HashSet<>());

        assertFalse(changed);
        assertEquals("A1", idOf(planned.get(0)));
    }

    private List<PlannedPlacement> plan(List<Nozzle> nozzles, List<JobPlacement> placements,
            boolean separate) {
        SimplePnpJobPlanner planner = new SimplePnpJobPlanner();
        planner.setSeparateBackgroundFeederPicks(separate);
        return planner.plan(head(nozzles.toArray(new Nozzle[0])), placements,
                new ArrayList<>(Collections.singletonList(tip)));
    }

    private List<Nozzle> twoNozzles() {
        return Arrays.asList(nozzle("N1", tip), nozzle("N2", tip));
    }

    private Head head(Nozzle... nozzles) {
        Head head = mock(Head.class);
        when(head.getMachine()).thenReturn(machine);
        when(head.getNozzles()).thenReturn(Arrays.asList(nozzles));
        for (Nozzle nozzle : nozzles) {
            when(nozzle.getHead()).thenReturn(head);
        }
        return head;
    }

    private Nozzle nozzle(String name, NozzleTip nozzleTip) {
        Nozzle nozzle = mock(Nozzle.class);
        when(nozzle.getName()).thenReturn(name);
        when(nozzle.getNozzleTip()).thenReturn(nozzleTip);
        return nozzle;
    }

    private Part part(String id, NozzleTip... tips) {
        org.openpnp.model.Package packag = new org.openpnp.model.Package(id + "-pkg");
        if (tips.length == 0) {
            packag.addCompatibleNozzleTip(tip);
        }
        for (NozzleTip nozzleTip : tips) {
            packag.addCompatibleNozzleTip(nozzleTip);
        }
        Part part = new Part(id);
        part.setPackage(packag);
        return part;
    }

    private JobPlacement placement(String id, Part part) {
        Placement placement = new Placement(id);
        placement.setPart(part);
        return new JobPlacement(new BoardLocation(new Board()), placement);
    }

    private Feeder stubFeeder(Part part, String id, boolean background) throws Exception {
        Feeder feeder = backgroundFeeder(id, background);
        when(feeder.getPart()).thenReturn(part);
        when(feeder.isEnabled()).thenReturn(true);
        when(feeder.getPriority()).thenReturn(Feeder.Priority.Normal);
        when(feeder.getPickLocation()).thenReturn(new Location(LengthUnit.Millimeters, 10, 20, 0, 0));
        machine.addFeeder(feeder);
        return feeder;
    }

    private Feeder backgroundFeeder(String id, boolean background) {
        Feeder feeder = mock(Feeder.class);
        when(feeder.getId()).thenReturn(id);
        when(feeder.getName()).thenReturn(id);
        when(feeder.feedsNextPartInBackground()).thenReturn(background);
        return feeder;
    }

    private PlannedPlacement assigned(Nozzle nozzle, Feeder feeder, String placementId) {
        Part part = part(placementId);
        JobPlacement jobPlacement = placement(placementId, part);
        jobPlacement.setPlannedFeeder(feeder);
        return new PlannedPlacement(nozzle, tip, jobPlacement, null);
    }

    private String idOf(PlannedPlacement plannedPlacement) {
        return plannedPlacement.jobPlacement.getPlacement().getId();
    }
}
