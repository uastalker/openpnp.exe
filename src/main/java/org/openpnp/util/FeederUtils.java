package org.openpnp.util;
import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;
import org.pmw.tinylog.Logger;
import org.openpnp.spi.Feeder;
import org.openpnp.spi.Machine;
import org.openpnp.spi.Head;
import org.openpnp.model.Length;
import org.openpnp.model.Location;
import org.openpnp.model.Package;
import org.openpnp.model.Part;
import org.openpnp.model.Placement;
import org.openpnp.model.Configuration;

public class FeederUtils {

    // Find an enabled feeder for a Part.
    //
    // If there is more than one feeder available, return a preferred feeder
    // if it is specified and still valid. Otherwise pick the closest to
    // the specified datum location, or closest to the default head.
    //
    public static Feeder findFeeder(Machine machine,Part part,Feeder preference,Location datum) throws Exception {
        return findClosest(machine,findFeeders(machine,part),preference,datum);
    }

    public static Feeder findClosest(Machine machine,List<Feeder> feeders,Feeder preference,Location datum) throws Exception {
        Head head = machine.getDefaultHead();
        if (datum==null) {
            datum = head.getDefaultCamera().getLocation();
        }

        if (feeders.isEmpty()) {
            return null;
        }

        if (feeders.contains(preference)) {
            return preference;
        }

        Feeder closestFeeder = null;
        double closestCost = 0;
        for(Feeder feeder : feeders) {
            Location pickLocation;
            try {
                pickLocation = feeder.getPickLocation();
            }
            catch (Exception e) {
                // The job error dialog can select this feeder. A bare location
                // error would otherwise be reported against the part.
                throw new FeederProblem(feeder, e);
            }
            double cost = datum.getLinearDistanceTo(pickLocation);
            if (closestFeeder==null || cost<closestCost) {
                closestCost = cost;
                closestFeeder = feeder;
            }
        }
        return closestFeeder;
    }

    /**
     * A feeder that serves this part, including one that is disabled.
     * The preferred feeder wins when it serves the part. This is the feeder
     * a feed error should show, after the enabled search has already failed.
     */
    public static Feeder feederForPart(Machine machine, Part part, Feeder preference) {
        if (part == null) {
            return null;
        }
        if (preference != null && preference.getPart() == part) {
            return preference;
        }
        if (machine == null) {
            return null;
        }
        for (Feeder feeder : machine.getFeeders()) {
            if (feeder.getPart() == part) {
                return feeder;
            }
        }
        return null;
    }

    // Find all enabled feeders for a Part, then filter by priority
    public static List<Feeder> findFeeders(Machine machine,Part part) throws Exception {
        ArrayList<Feeder> feeders = new ArrayList<Feeder>();
        Feeder.Priority highestPriority = Feeder.Priority.Low;
        for (Feeder feeder : machine.getFeeders()) {
            if (feeder.getPart() == part && feeder.isEnabled()) {
                feeders.add(feeder);
                Feeder.Priority p = feeder.getPriority();
                if (p.ordinal()<highestPriority.ordinal()) {  // NB enum ordinal values are larger for low priorities
                    highestPriority = p;
                }
            }
        }
        ArrayList<Feeder> filteredFeeders = new ArrayList<Feeder>();
        for (Feeder feeder : feeders) {
            if (feeder.getPriority()==highestPriority) {
                filteredFeeders.add(feeder);
            }
        }

        return filteredFeeders;
    }

    /**
     * A pick-location failure that still knows which feeder failed.
     */
    public static class FeederProblem extends Exception {
        private static final long serialVersionUID = 1L;

        private final Feeder feeder;

        public FeederProblem(Feeder feeder, Exception cause) {
            super(cause.getMessage() != null ? cause.getMessage() : cause.toString(), cause);
            this.feeder = feeder;
        }

        public Feeder getFeeder() {
            return feeder;
        }
    }

}
