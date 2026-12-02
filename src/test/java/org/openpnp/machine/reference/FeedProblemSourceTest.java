package org.openpnp.machine.reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.openpnp.model.LengthUnit;
import org.openpnp.model.Location;
import org.openpnp.model.Part;
import org.openpnp.spi.Camera;
import org.openpnp.spi.Feeder;
import org.openpnp.spi.Head;
import org.openpnp.spi.JobProcessor.JobProcessorException;
import org.openpnp.spi.Machine;
import org.openpnp.spi.base.AbstractPnpJobProcessor;
import org.openpnp.util.FeederUtils;

public class FeedProblemSourceTest {
    @Test
    public void disabledFeederIsTheFeedError() throws Exception {
        Part part = part("R1");
        Feeder feeder = feeder(part, false);
        Machine machine = machineWith(feeder);

        JobProcessorException error = assertThrows(JobProcessorException.class,
                () -> AbstractPnpJobProcessor.findFeeder(machine, part, null, null));

        assertSame(feeder, error.getSource());
        assertTrue(error.getMessage().contains("R1"));
    }

    @Test
    public void preferredDisabledFeederWinsOverASpare() throws Exception {
        Part part = part("R1");
        Feeder spare = feeder(part, false);
        Feeder used = feeder(part, false);
        Machine machine = machineWith(spare, used);

        JobProcessorException error = assertThrows(JobProcessorException.class,
                () -> AbstractPnpJobProcessor.findFeeder(machine, part, used, null));

        assertSame(used, error.getSource());
    }

    @Test
    public void missingFeederStaysAPartError() throws Exception {
        Part part = part("R1");
        Machine machine = machineWith();

        JobProcessorException error = assertThrows(JobProcessorException.class,
                () -> AbstractPnpJobProcessor.findFeeder(machine, part, null, null));

        assertSame(part, error.getSource());
    }

    @Test
    public void enabledFeederIsStillUsed() throws Exception {
        Part part = part("R1");
        Feeder feeder = feeder(part, true);
        Machine machine = machineWith(feeder);

        assertSame(feeder, AbstractPnpJobProcessor.findFeeder(machine, part, null, null));
    }

    @Test
    public void pickLocationFailureNamesThatFeeder() throws Exception {
        Part part = part("R1");
        Feeder feeder = feeder(part, true);
        when(feeder.getPickLocation()).thenThrow(new Exception("slot has no location"));
        Machine machine = machineWith(feeder);

        JobProcessorException error = assertThrows(JobProcessorException.class,
                () -> AbstractPnpJobProcessor.findFeeder(machine, part, null, null));

        assertSame(feeder, error.getSource());
        assertEquals("slot has no location", error.getMessage());
    }

    @Test
    public void feedProblemSourcePrefersAKnownFeeder() throws Exception {
        Part part = part("R1");
        Feeder failed = feeder(part, false);
        Feeder other = feeder(part, false);
        JobProcessorException feederError = new JobProcessorException(failed, "feed failed");

        assertSame(failed, ReferencePnpJobProcessor.feedProblemSource(feederError, other, part));
        assertSame(failed, ReferencePnpJobProcessor.feedProblemSource(
                new Exception("Feeder pick location must not be null"), failed, part));
        assertSame(part, ReferencePnpJobProcessor.feedProblemSource(
                new JobProcessorException(part, "No package set"), null, part));
        assertSame(part, ReferencePnpJobProcessor.feedProblemSource(new Exception("x"), null, part));
    }

    private static Part part(String id) {
        Part part = mock(Part.class);
        when(part.getId()).thenReturn(id);
        return part;
    }

    private static Feeder feeder(Part part, boolean enabled) throws Exception {
        Feeder feeder = mock(Feeder.class);
        when(feeder.getPart()).thenReturn(part);
        when(feeder.isEnabled()).thenReturn(enabled);
        when(feeder.getPriority()).thenReturn(Feeder.Priority.Normal);
        when(feeder.getPickLocation()).thenReturn(new Location(LengthUnit.Millimeters, 1, 2, 0, 0));
        return feeder;
    }

    private static Machine machineWith(Feeder... feeders) throws Exception {
        Machine machine = mock(Machine.class);
        Head head = mock(Head.class);
        Camera camera = mock(Camera.class);
        when(machine.getDefaultHead()).thenReturn(head);
        when(head.getDefaultCamera()).thenReturn(camera);
        when(camera.getLocation()).thenReturn(new Location(LengthUnit.Millimeters, 0, 0, 0, 0));
        if (feeders.length == 0) {
            when(machine.getFeeders()).thenReturn(Collections.emptyList());
        }
        else {
            when(machine.getFeeders()).thenReturn(Arrays.asList(feeders));
        }
        return machine;
    }
}
