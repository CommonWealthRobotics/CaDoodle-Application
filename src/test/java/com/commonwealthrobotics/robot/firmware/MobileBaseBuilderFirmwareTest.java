package com.commonwealthrobotics.robot.firmware;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;

class MobileBaseBuilderFirmwareTest {
    @TempDir Path temporary;

    @Test
    void publicApiExportsRegisteredBuilderWithoutInitializingHardwareOrFetchingTemplates() throws Exception {
        FirmwareExporterTest.Fixture fixture = new FirmwareExporterTest.Fixture();
        fixture.controllers.clear();
        fixture.limbs.clear();
        CaDoodleFile project = FirmwareExporterTest.project(temporary, "42-robot", fixture.builder);
        doCallRealMethod().when(fixture.builder).getFirmware(project);
        Path output = fixture.builder.getFirmware(project).toPath();
        assertEquals(temporary.resolve("Firmware/42-robot-firmware"), output);
        assertTrue(Files.isRegularFile(output.resolve("robot_config.json")));
        assertTrue(Files.isRegularFile(output.resolve("controller/controller_config.json")));
        verify(fixture.builder, atLeastOnce()).getMobileBase();
    }

    @Test
    void publicApiRejectsMissingProjectAndUnregisteredBuilder() throws Exception {
        FirmwareExporterTest.Fixture fixture = new FirmwareExporterTest.Fixture();
        doCallRealMethod().when(fixture.builder).getFirmware(null);
        assertThrows(IllegalArgumentException.class, () -> fixture.builder.getFirmware(null));
        CaDoodleFile project = FirmwareExporterTest.project(temporary, "42-robot", fixture.builder);
        project.getRobots().clear();
        doCallRealMethod().when(fixture.builder).getFirmware(project);
        assertThrows(IllegalArgumentException.class, () -> fixture.builder.getFirmware(project));
        assertFalse(Files.exists(temporary.resolve("Firmware")));
    }
}
