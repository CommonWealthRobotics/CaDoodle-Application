package com.neuronrobotics.bowlerstudio;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class VitaminDocumentationTest {
	@Test
	void descriptionsUseExactKeysAndExcludeReservedFlatMetadata() {
		Map<String, Object> metadata = new HashMap<>();
		metadata.put("outerDiameter", "Outside diameter in mm.");
		metadata.put("scriptGit", "https://example.com/repo.git");
		metadata.put("scriptFile", "part.groovy");
		metadata.put("actuator", "true");
		metadata.put("shaft", "true");
		metadata.put("illustrationSize", "M3");
		metadata.put("blank", "  ");
		metadata.put("numeric", 3);
		for (VitaminDocumentation.View view : VitaminDocumentation.View.values())
			metadata.put(view.getKey(), "documentation/images/part/" + view.getLabel() + ".png");
		assertEquals("Outside diameter in mm.", VitaminDocumentation.description(metadata, "outerDiameter").get());
		assertFalse(VitaminDocumentation.description(metadata, "OuterDiameter").isPresent());
		assertFalse(VitaminDocumentation.description(metadata, "diameter").isPresent());
		for (String key : metadata.keySet()) {
			if (!key.equals("outerDiameter"))
				assertFalse(VitaminDocumentation.description(metadata, key).isPresent(), key);
		}
		assertEquals("M3", VitaminDocumentation.sampleSize(metadata).get());
	}

	@Test
	void onlyRelativeDocumentationImagePathsAreAccepted() {
		Map<String, Object> metadata = new HashMap<>();
		String key = VitaminDocumentation.View.TOP.getKey();
		for (String invalid : new String[]{"https://example.com/top.png", "/documentation/images/a/top.png",
				"documentation/images/../top.png", "documentation/images/a/./top.png",
				"documentation/images/a//top.png", "documentation/images/a\\top.png", "top.png", ""}) {
			metadata.put(key, invalid);
			assertFalse(VitaminDocumentation.imagePath(metadata, VitaminDocumentation.View.TOP).isPresent(), invalid);
		}
		metadata.put(key, "documentation/images/part/top.png");
		assertEquals("documentation/images/part/top.png",
				VitaminDocumentation.imagePath(metadata, VitaminDocumentation.View.TOP).get());
	}
}
