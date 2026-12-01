package org.openpnp.machine.photon;

import com.google.common.io.Files;
import org.junit.jupiter.api.Test;
import org.openpnp.model.Configuration;
import org.openpnp.model.LengthUnit;
import org.openpnp.model.Location;
import org.openpnp.spi.Machine;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PhotonRailScanTest {
    @Test
    public void railPlanSnapsAnOutOfOrderAddressAndSkipsTheOtherRail() throws Exception {
        Map<Integer, Location> slots = new TreeMap<>();
        slots.put(1, mm(0, 100, 14));
        slots.put(2, mm(17, 100.2, 14));
        slots.put(19, mm(17 * 18, 100, 14));
        slots.put(49, mm(17 * 19, 101, 14));
        slots.put(21, mm(17 * 20, 100, 14));
        slots.put(7, mm(17 * 4, 250, 14));
        slots.put(8, mm(-100, 100, 14));

        PhotonRailScan.Plan plan = PhotonRailScan.plan(slots, null);

        assertEquals(17, plan.pitch, 1e-9);
        assertTrue(plan.alongX);
        assertEquals(5, plan.order.size());
        assertEquals(1, plan.order.get(0).address);
        assertEquals(0, plan.order.get(0).index);
        assertEquals(49, plan.order.get(3).address);
        assertEquals(19, plan.order.get(3).index);
        assertEquals(21, plan.order.get(4).address);
        assertEquals(1, plan.unassignable.size());
        assertEquals(Integer.valueOf(8), plan.unassignable.get(0));

        Location firstAim = PhotonRailScan.aim(plan, null, 0, 19);
        assertEquals(17 * 19, firstAim.getX(), 1e-9);
        assertEquals(100.1, firstAim.getY(), 1e-9);

        Location carried = PhotonRailScan.aim(plan, mm(10, 20, 0), 1, 3);
        assertEquals(44, carried.getX(), 1e-9);
        assertEquals(20, carried.getY(), 1e-9);
    }

    @Test
    public void railPlanFollowsSlotsOneAndTwoWhenTheRailRunsAlongY() throws Exception {
        Map<Integer, Location> slots = new TreeMap<>();
        slots.put(1, mm(100, 0, 14));
        slots.put(2, mm(100.2, -17, 14));
        slots.put(19, mm(101, -17 * 18, 14));
        slots.put(7, mm(250, -17 * 4, 14));
        slots.put(8, mm(100, 50, 14));

        PhotonRailScan.Plan plan = PhotonRailScan.plan(slots, null);

        assertEquals(-17, plan.pitch, 1e-9);
        assertEquals(false, plan.alongX);
        assertEquals(3, plan.order.size());
        assertEquals(1, plan.order.get(0).address);
        assertEquals(0, plan.order.get(0).index);
        assertEquals(19, plan.order.get(2).address);
        assertEquals(18, plan.order.get(2).index);
        assertEquals(1, plan.unassignable.size());
        assertEquals(Integer.valueOf(8), plan.unassignable.get(0));

        Location firstAim = PhotonRailScan.aim(plan, null, 0, 18);
        assertEquals(100.1, firstAim.getX(), 1e-9);
        assertEquals(-17 * 18, firstAim.getY(), 1e-9);

        Location carried = PhotonRailScan.aim(plan, mm(10, 20, 0), 1, 3);
        assertEquals(10, carried.getX(), 1e-9);
        assertEquals(20 - 34, carried.getY(), 1e-9);
    }

    @Test
    public void railPlanKeepsTheFarSlotWhenTheAnchorPairIsSlightlyShort() throws Exception {
        Map<Integer, Location> slots = new TreeMap<>();
        slots.put(1, mm(45.303, 415.252, 4));
        slots.put(2, mm(45.097, 399.749, 4));
        slots.put(6, mm(24.588, 339.426, 4));
        slots.put(7, mm(24.588, 323.426, 4));
        slots.put(8, mm(24.588, 307.426, 4));
        slots.put(9, mm(24.588, 292.426, 4));
        slots.put(10, mm(24.588, 276.426, 4));
        slots.put(11, mm(24.588, 260.426, 4));
        slots.put(12, mm(24.588, 244.426, 4));
        slots.put(25, mm(25.34, 33.899, 4));

        PhotonRailScan.Plan plan = PhotonRailScan.plan(slots, null);

        assertEquals(false, plan.alongX);
        assertTrue(Math.abs(plan.pitch + 16) < 0.05);
        assertEquals(0, plan.unassignable.size());
        assertEquals(25, plan.order.get(plan.order.size() - 1).address);
        assertEquals(24, plan.order.get(plan.order.size() - 1).index);
        Location farAim = PhotonRailScan.aim(plan, null, 0, 24);
        assertEquals((45.303 + 45.097) / 2.0, farAim.getX(), 1e-9);
        assertEquals(415.252 + plan.pitch * 24, farAim.getY(), 1e-6);
    }

    @Test
    public void railPlanRejectsAnchorsThatAreNotOnTheNoseFiducials() {
        Map<Integer, Location> slots = new TreeMap<>();
        slots.put(1, mm(0, 100, 14));
        slots.put(2, mm(17, 110, 14));

        Exception error = assertThrows(Exception.class, () -> PhotonRailScan.plan(slots, null));
        assertTrue(error.getMessage().contains("17.000"));
    }

    @Test
    public void movingASlotKeepsThePickLocation() throws Exception {
        File workingDirectory = new File(Files.createTempDir(), ".openpnp");
        Configuration.initialize(workingDirectory);
        Configuration.get().load();
        Machine machine = Configuration.get().getMachine();

        PhotonFeeder feeder = new PhotonFeeder();
        machine.addFeeder(feeder);
        feeder.setSlotAddress(19);
        feeder.getSlot().setLocation(mm(306, 200, 10));
        feeder.setOffset(new Location(LengthUnit.Millimeters, -2, 15, -1, 90));
        Location pickBefore = feeder.getPickLocation();

        PhotonRailScan.applySlotLocation(machine, 19, mm(306, 200, 10), mm(301, 198, 14));

        Location pickAfter = feeder.getPickLocation();
        assertEquals(pickBefore.getX(), pickAfter.getX(), 1e-6);
        assertEquals(pickBefore.getY(), pickAfter.getY(), 1e-6);
        assertEquals(pickBefore.getZ(), pickAfter.getZ(), 1e-6);
        assertEquals(pickBefore.getRotation(), pickAfter.getRotation(), 1e-6);
        assertEquals(301, feeder.getSlot().getLocation().getX(), 1e-9);
        assertEquals(14, feeder.getSlot().getLocation().getZ(), 1e-9);
        assertEquals(3, feeder.getOffset().getX(), 1e-9);
        assertEquals(17, feeder.getOffset().getY(), 1e-9);
        assertEquals(-5, feeder.getOffset().getZ(), 1e-9);

        PhotonFeeder turned = new PhotonFeeder();
        machine.addFeeder(turned);
        turned.setSlotAddress(20);
        Location storedTurned = new Location(LengthUnit.Millimeters, 306, 200, 10, 90);
        Location updatedTurned = new Location(LengthUnit.Millimeters, 301, 198, 14, 90);
        turned.getSlot().setLocation(storedTurned);
        turned.setOffset(new Location(LengthUnit.Millimeters, -2, 15, -1, 0));
        Location turnedPickBefore = turned.getPickLocation();

        PhotonRailScan.applySlotLocation(machine, 20, storedTurned, updatedTurned);

        Location turnedPickAfter = turned.getPickLocation();
        assertEquals(turnedPickBefore.getX(), turnedPickAfter.getX(), 1e-6);
        assertEquals(turnedPickBefore.getY(), turnedPickAfter.getY(), 1e-6);
        assertEquals(turnedPickBefore.getZ(), turnedPickAfter.getZ(), 1e-6);
        assertEquals(turnedPickBefore.getRotation(), turnedPickAfter.getRotation(), 1e-6);
        assertEquals(0, turned.getOffset().getX(), 1e-6);
        assertEquals(10, turned.getOffset().getY(), 1e-6);
        assertEquals(-5, turned.getOffset().getZ(), 1e-6);
        assertEquals(90, turned.getSlot().getLocation().getRotation(), 1e-9);
    }

    private static Location mm(double x, double y, double z) {
        return new Location(LengthUnit.Millimeters, x, y, z, 0);
    }
}
