package org.openpnp.machine.photon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.JOptionPane;

import org.openpnp.Translations;
import org.openpnp.gui.MainFrame;
import org.openpnp.gui.support.MessageBoxes;
import org.openpnp.machine.reference.ReferenceMachine;
import org.openpnp.machine.reference.camera.ReferenceCamera;
import org.openpnp.machine.reference.solutions.VisionSolutions;
import org.openpnp.model.Configuration;
import org.openpnp.model.Length;
import org.openpnp.model.LengthUnit;
import org.openpnp.model.Location;
import org.openpnp.spi.Camera;
import org.openpnp.spi.Feeder;
import org.openpnp.spi.Machine;
import org.openpnp.util.MovableUtils;
import org.openpnp.util.UiUtils;
import org.pmw.tinylog.Logger;

/**
 * Vision alignment of Photon slot locations from the center fiducial on each
 * feeder nose board. Ported from ViperPNP's rail scan: slots 1 and 2, taught
 * on that fiducial, define the rail, and every other occupied slot on the same
 * rail is moved onto the fiducial the camera finds there. The rail follows
 * those two slots, whether they run along X or along Y.
 *
 * <p>When a slot moves, the part offset of every feeder in that slot is shifted
 * in the slot's own frame, so the physical pick location stays where it was.
 */
public final class PhotonRailScan {
    /** Center nose fiducial. The two smaller side dots are about 2 mm away and are rejected. */
    public static final double FIDUCIAL_DIAMETER_MM = 1.5;

    static final double ACCEPT_DISTANCE_MM = 1.0;

    /** A half-millimetre error between slots 1 and 2 must not walk the far end into the next pocket. */
    private static final double PITCH_ADJUST_MM = 1.0;

    private static final double[][] SEARCH_PATTERN = {{0, 0}, {0, 3}, {0, -3}, {3, 0}, {-3, 0}};

    private PhotonRailScan() {
    }

    public static final class Result {
        public final int found;
        public final int total;
        public final List<Integer> inferred;
        public final List<Integer> unassignable;
        public final double maxDriftMm;

        Result(int found, int total, List<Integer> inferred, List<Integer> unassignable,
                double maxDriftMm) {
            this.found = found;
            this.total = total;
            this.inferred = inferred;
            this.unassignable = unassignable;
            this.maxDriftMm = maxDriftMm;
        }

        public String describe() {
            return String.format(Translations.getString("PhotonRailScan.Result.message"),
                    found,
                    total,
                    formatAddresses(inferred),
                    formatAddresses(unassignable),
                    String.format(Locale.US, "%.3f", maxDriftMm));
        }

        private static String formatAddresses(List<Integer> addresses) {
            if (addresses.isEmpty()) {
                return Translations.getString("PhotonRailScan.Result.none");
            }
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < addresses.size(); i++) {
                if (i > 0) {
                    builder.append(", ");
                }
                builder.append(addresses.get(i));
            }
            return builder.toString();
        }
    }

    /**
     * Asks before moving the machine, then runs {@link #scan(Machine)} on the machine thread.
     */
    public static void promptAndScan() {
        int choice = JOptionPane.showConfirmDialog(MainFrame.get(),
                Translations.getString("PhotonRailScan.Confirm.message"),
                Translations.getString("PhotonRailScan.Confirm.title"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        UiUtils.submitUiMachineTask(() -> scan(Configuration.get().getMachine()),
                result -> MessageBoxes.infoBox(
                        Translations.getString("PhotonRailScan.Result.title"), result.describe()),
                throwable -> MessageBoxes.errorBox(MainFrame.get(),
                        Translations.getString("PhotonRailScan.Result.title"), throwable));
    }

    /**
     * Runs on the machine thread. Slots 1 and 2 must already be captured on the center nose fiducial.
     */
    public static Result scan(Machine machine) throws Exception {
        if (!machine.isEnabled() || !machine.isHomed()) {
            throw new Exception(Translations.getString("PhotonRailScan.Error.notReady"));
        }
        Camera camera = machine.getDefaultHead() == null ? null
                : machine.getDefaultHead().getDefaultCamera();
        if (!(camera instanceof ReferenceCamera) || !(machine instanceof ReferenceMachine)) {
            throw new Exception(Translations.getString("PhotonRailScan.Error.noCamera"));
        }
        ReferenceCamera referenceCamera = (ReferenceCamera) camera;
        ReferenceMachine referenceMachine = (ReferenceMachine) machine;

        Map<Integer, Location> slots = new TreeMap<>();
        Map<Integer, PhotonFeeder> feeders = new TreeMap<>();
        for (Feeder feeder : machine.getFeeders()) {
            if (feeder instanceof PhotonFeeder) {
                PhotonFeeder photonFeeder = (PhotonFeeder) feeder;
                if (photonFeeder.getSlotAddress() != null && photonFeeder.getSlot() != null
                        && photonFeeder.getSlot().getLocation() != null) {
                    feeders.putIfAbsent(photonFeeder.getSlotAddress(), photonFeeder);
                    slots.putIfAbsent(photonFeeder.getSlotAddress(),
                            photonFeeder.getSlot().getLocation().convertToUnits(LengthUnit.Millimeters));
                }
            }
        }

        Plan plan = plan(slots, null);
        VisionSolutions vision = referenceMachine.getVisionSolutions().setMachine(referenceMachine);
        Length diameter = new Length(FIDUCIAL_DIAMETER_MM, LengthUnit.Millimeters);
        Logger.info("Photon rail scan started for {} slots, pitch {} mm along {}",
                plan.order.size(), String.format(Locale.US, "%.3f", plan.pitch),
                plan.alongX ? "X" : "Y");

        List<Miss> misses = new ArrayList<>();
        double maxDrift = 0;
        int foundCount = 0;
        Location lastFound = null;
        int lastIndex = 0;
        for (SlotOnRail slot : plan.order) {
            Location stored = slots.get(slot.address);
            Location aim = aim(plan, lastFound, lastIndex, slot.index);
            Location found = null;
            for (double[] offset : SEARCH_PATTERN) {
                Location probe = aim.add(new Location(LengthUnit.Millimeters, offset[0], offset[1], 0, 0));
                MovableUtils.moveToLocationAtSafeZ(referenceCamera,
                        referenceCamera.getLocation().derive(probe, true, true, false, false));
                try {
                    found = vision.centerInOnSubjectLocation(referenceCamera, referenceCamera, diameter,
                            "Rail scan slot " + slot.address, false);
                    break;
                }
                catch (Exception miss) {
                    Logger.debug("Photon rail scan slot {} missed at {}: {}",
                            slot.address, probe, miss.getMessage());
                }
            }
            double rejectedDistance = 0;
            if (found != null) {
                Location foundMm = found.convertToUnits(LengthUnit.Millimeters);
                double distance = Math.hypot(foundMm.getX() - aim.getX(), foundMm.getY() - aim.getY());
                if (distance > ACCEPT_DISTANCE_MM) {
                    rejectedDistance = distance;
                    found = null;
                }
                else {
                    found = foundMm;
                }
            }
            if (found == null) {
                misses.add(new Miss(slot.address, aim));
                if (rejectedDistance > 0) {
                    Logger.info("Photon rail scan slot {} rejected a mark {} mm off the rail",
                            slot.address, String.format(Locale.US, "%.3f", rejectedDistance));
                }
                else {
                    Logger.info("Photon rail scan slot {} fiducial not found", slot.address);
                }
                continue;
            }
            Location updated = new Location(LengthUnit.Millimeters, found.getX(), found.getY(),
                    plan.slotZ, stored.getRotation());
            double drift = Math.hypot(found.getX() - aim.getX(), found.getY() - aim.getY());
            applySlotLocation(machine, slot.address, stored, updated);
            slots.put(slot.address, updated);
            lastFound = found;
            lastIndex = slot.index;
            foundCount++;
            maxDrift = Math.max(maxDrift, drift);
            Logger.info("Photon rail scan slot {} set to {}, {} (drift {} mm)",
                    slot.address,
                    String.format(Locale.US, "%.3f", found.getX()),
                    String.format(Locale.US, "%.3f", found.getY()),
                    String.format(Locale.US, "%.3f", drift));
        }

        List<Integer> inferred = new ArrayList<>();
        for (Miss miss : misses) {
            PhotonFeeder feeder = feeders.get(miss.address);
            Location stored = feeder.getSlot().getLocation().convertToUnits(LengthUnit.Millimeters);
            Location updated = new Location(LengthUnit.Millimeters, miss.aim.getX(), miss.aim.getY(),
                    plan.slotZ, stored.getRotation());
            applySlotLocation(machine, miss.address, stored, updated);
            inferred.add(miss.address);
            Logger.info("Photon rail scan slot {} inferred at {}, {}",
                    miss.address,
                    String.format(Locale.US, "%.3f", miss.aim.getX()),
                    String.format(Locale.US, "%.3f", miss.aim.getY()));
        }
        Logger.info("Photon rail scan finished: found {}, inferred {}", foundCount, inferred);
        return new Result(foundCount, plan.order.size(), inferred, plan.unassignable, maxDrift);
    }

    static final class SlotOnRail {
        final int address;
        final int index;

        SlotOnRail(int address, int index) {
            this.address = address;
            this.index = index;
        }
    }

    static final class Plan {
        final double pitch;
        final boolean alongX;
        final double across;
        final double slotZ;
        final Location anchor;
        final List<SlotOnRail> order;
        final List<Integer> unassignable;

        Plan(double pitch, boolean alongX, double across, double slotZ, Location anchor,
                List<SlotOnRail> order, List<Integer> unassignable) {
            this.pitch = pitch;
            this.alongX = alongX;
            this.across = across;
            this.slotZ = slotZ;
            this.anchor = anchor;
            this.order = order;
            this.unassignable = unassignable;
        }
    }

    /**
     * @param slotsMillimeters taught slot locations, one per address, in millimeters
     * @param onlyAddress when non-null, only that address is placed on the rail
     */
    static Plan plan(Map<Integer, Location> slotsMillimeters, Integer onlyAddress) throws Exception {
        Location anchor1 = slotsMillimeters.get(1);
        Location anchor2 = slotsMillimeters.get(2);
        if (anchor1 == null || anchor2 == null) {
            throw new Exception(Translations.getString("PhotonRailScan.Error.anchors"));
        }
        double travelX = anchor2.getX() - anchor1.getX();
        double travelY = anchor2.getY() - anchor1.getY();
        boolean alongX = Math.abs(travelX) >= Math.abs(travelY);
        double anchorPitch = alongX ? travelX : travelY;
        double sideways = alongX ? travelY : travelX;
        if (Math.abs(sideways) > 3 || Math.abs(anchorPitch) < 10 || Math.abs(anchorPitch) > 25) {
            throw new Exception(String.format(Translations.getString("PhotonRailScan.Error.model"),
                    String.format(Locale.US, "%.3f", anchorPitch),
                    String.format(Locale.US, "%.3f", sideways)));
        }
        double across = alongX ? (anchor1.getY() + anchor2.getY()) / 2.0
                : (anchor1.getX() + anchor2.getX()) / 2.0;
        double anchorAcross = alongX ? anchor1.getY() : anchor1.getX();
        double anchorAlong = alongX ? anchor1.getX() : anchor1.getY();
        int anchorRail = (int) Math.round(anchorAcross / 100.0);
        List<Double> alongs = new ArrayList<>();
        for (Location location : slotsMillimeters.values()) {
            double acrossCoord = alongX ? location.getY() : location.getX();
            if ((int) Math.round(acrossCoord / 100.0) == anchorRail) {
                alongs.add(alongX ? location.getX() : location.getY());
            }
        }
        double pitch = refinePitch(anchorPitch, alongs);
        TreeMap<Integer, Integer> addressByIndex = new TreeMap<>();
        List<Integer> unassignable = new ArrayList<>();
        for (Map.Entry<Integer, Location> entry : slotsMillimeters.entrySet()) {
            if (onlyAddress != null && !onlyAddress.equals(entry.getKey())) {
                continue;
            }
            Location location = entry.getValue();
            double acrossCoord = alongX ? location.getY() : location.getX();
            if ((int) Math.round(acrossCoord / 100.0) != anchorRail) {
                continue;
            }
            double alongCoord = alongX ? location.getX() : location.getY();
            int index = (int) Math.round((alongCoord - anchorAlong) / pitch);
            double gridError = Math.abs(alongCoord - (anchorAlong + pitch * index));
            if (index < 0 || index > 60 || gridError > Math.abs(pitch) / 2.0
                    || addressByIndex.containsKey(index)) {
                unassignable.add(entry.getKey());
                continue;
            }
            addressByIndex.put(index, entry.getKey());
        }
        if (addressByIndex.isEmpty()) {
            throw new Exception(Translations.getString("PhotonRailScan.Error.none"));
        }
        List<SlotOnRail> order = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : addressByIndex.entrySet()) {
            order.add(new SlotOnRail(entry.getValue(), entry.getKey()));
        }
        return new Plan(pitch, alongX, across, anchor1.getZ(), anchor1, order, unassignable);
    }

    /**
     * Keeps the anchor pitch unless the other taught slots on the rail agree on a step
     * within {@link #PITCH_ADJUST_MM}. The sign still comes from slots 1 and 2.
     */
    static double refinePitch(double anchorPitch, List<Double> alongs) {
        if (alongs.size() < 3) {
            return anchorPitch;
        }
        List<Double> sorted = new ArrayList<>(alongs);
        Collections.sort(sorted);
        List<Double> units = new ArrayList<>();
        double anchorAbs = Math.abs(anchorPitch);
        for (int i = 1; i < sorted.size(); i++) {
            double gap = Math.abs(sorted.get(i) - sorted.get(i - 1));
            int steps = (int) Math.round(gap / anchorAbs);
            if (steps < 1) {
                continue;
            }
            double unit = gap / steps;
            if (unit >= 10 && unit <= 25) {
                units.add(unit);
            }
        }
        if (units.isEmpty()) {
            return anchorPitch;
        }
        Collections.sort(units);
        int mid = units.size() / 2;
        double median = units.get(mid);
        if (units.size() % 2 == 0) {
            median = (units.get(mid - 1) + median) / 2.0;
        }
        if (Math.abs(median - anchorAbs) > PITCH_ADJUST_MM) {
            return anchorPitch;
        }
        return Math.copySign(median, anchorPitch);
    }

    static Location aim(Plan plan, Location lastFound, int lastIndex, int index) {
        if (plan.alongX) {
            if (lastFound != null) {
                return new Location(LengthUnit.Millimeters,
                        lastFound.getX() + plan.pitch * (index - lastIndex), lastFound.getY(), 0, 0);
            }
            return new Location(LengthUnit.Millimeters,
                    plan.anchor.getX() + plan.pitch * index, plan.across, 0, 0);
        }
        if (lastFound != null) {
            return new Location(LengthUnit.Millimeters,
                    lastFound.getX(), lastFound.getY() + plan.pitch * (index - lastIndex), 0, 0);
        }
        return new Location(LengthUnit.Millimeters,
                plan.across, plan.anchor.getY() + plan.pitch * index, 0, 0);
    }

    /**
     * Moves the slot onto {@code updated} and shifts feeder offsets so the pick stays put.
     * Both locations are millimeters.
     */
    static void applySlotLocation(Machine machine, int address, Location stored, Location updated) {
        Location worldShift = new Location(LengthUnit.Millimeters,
                stored.getX() - updated.getX(),
                stored.getY() - updated.getY(),
                stored.getZ() - updated.getZ(),
                0);
        Location localShift = worldShift.rotateXy(-stored.getRotation());
        for (Feeder feeder : machine.getFeeders()) {
            if (feeder instanceof PhotonFeeder) {
                PhotonFeeder photonFeeder = (PhotonFeeder) feeder;
                if (Integer.valueOf(address).equals(photonFeeder.getSlotAddress())
                        && photonFeeder.getOffset() != null) {
                    Location offset = photonFeeder.getOffset().convertToUnits(LengthUnit.Millimeters);
                    photonFeeder.setOffset(offset.add(localShift));
                }
            }
        }
        for (Feeder feeder : machine.getFeeders()) {
            if (feeder instanceof PhotonFeeder) {
                PhotonFeeder photonFeeder = (PhotonFeeder) feeder;
                if (Integer.valueOf(address).equals(photonFeeder.getSlotAddress())
                        && photonFeeder.getSlot() != null) {
                    photonFeeder.getSlot().setLocation(updated);
                    break;
                }
            }
        }
    }

    private static final class Miss {
        final int address;
        final Location aim;

        Miss(int address, Location aim) {
            this.address = address;
            this.aim = aim;
        }
    }
}
