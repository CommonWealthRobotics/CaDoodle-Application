package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.VitaminFrame;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

class CaDoodleBillOfMaterialsTest {
	@TempDir
	Path directory;

	@Test
	void retrievalCollectsBodiesLinksAndNestedBasesWithoutDoubleCountingSharedBases() {
		CaDoodleFile file = file();
		MobileBase root = base(vitamin("body"));
		MobileBase follower = base(vitamin("nested"));
		DHParameterKinematics chain = chain(vitamin("link"), follower);
		when(root.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>(Arrays.asList(chain)));
		register(file, "root", root);
		register(file, "follower", follower);

		VitaminBomManager bom = file.getBom();
		assertEquals(3, bom.getBomItemCount());
		assertSame(bom, file.getBom());
		assertEquals(3, bom.getBomItemCount());

		root.getVitamins().add(vitamin("added"));
		assertEquals(4, file.getBom().getBomItemCount());
		root.getVitamins().clear();
		assertEquals(2, file.getBom().getBomItemCount());
		when(chain.getFollowerMobileBase(0)).thenReturn(null);
		file.getRobots().remove("follower");
		assertEquals(1, file.getBom().getBomItemCount());
		file.getRobots().clear();
		assertEquals(0, file.getBom().getBomItemCount());
	}

	@Test
	void identicalNamesInDistinctPlacementsRemainDistinctAndSourcesAreNotModified() {
		CaDoodleFile file = file();
		VitaminLocation source = vitamin("motor");
		source.setFrame(VitaminFrame.LinkOrigin);
		MobileBase first = base(source);
		MobileBase second = base(vitamin("motor"));
		DHParameterKinematics chain = chain(vitamin("motor"), null);
		when(first.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>(Arrays.asList(chain)));
		register(file, "first", first);
		register(file, "second", second);

		assertEquals(3, file.getBom().getBomItemCount());
		assertEquals(3, file.getBom().getBomItemCount());
		assertEquals("motor", source.getName());
		assertEquals(VitaminFrame.LinkOrigin, source.getFrame());
	}

	@Test
	void refreshReplacesChangedVitaminsAndDiscardsPersistedStaleEntries() {
		CaDoodleFile file = file();
		MobileBase base = base(vitamin("original"));
		register(file, "robot", base);
		VitaminBomManager bom = file.getBom();
		bom.addVitamin(vitamin("stale"), false);
		base.getVitamins().set(0, vitamin("replacement"));
		file.updateBoM();
		assertEquals(1, bom.getBomItemCount());
		assertNull(bom.getByName("stale"));
		assertEquals("script", bom.getByName("robot/0/body/vitamin/0/replacement").getType());
		file.getRobots().clear();
		assertEquals(0, file.getBom().getBomItemCount());
	}

	@Test
	void robotNamesCannotOverwriteExistingShapeEntriesAndCopiesPreserveMetadata() {
		VitaminBomManager bom = new VitaminBomManager(directory.toFile());
		VitaminLocation existing = vitamin("robot/0/body/vitamin/0/motor");
		bom.addVitamin(existing, false);
		VitaminLocation source = vitamin("motor");
		source.setFrame(VitaminFrame.LinkOrigin);
		RobotBillOfMaterials.collect(bom, Arrays.asList(base(source)));
		assertEquals(2, bom.getBomItemCount());
		assertSame(existing, bom.getByName(existing.getName()));
		VitaminLocation copy = bom.getByName("robot/" + existing.getName());
		assertNotSame(source, copy);
		assertNotSame(source.getLocation(), copy.getLocation());
		assertEquals(source.getType(), copy.getType());
		assertEquals(source.getSize(), copy.getSize());
		assertEquals(source.getFrame(), copy.getFrame());
		assertEquals(source.isScript(), copy.isScript());
	}

	@Test
	void cyclicFollowerReferencesDoNotDuplicateVitamins() {
		CaDoodleFile file = file();
		MobileBase base = base(vitamin("body"));
		DHParameterKinematics chain = chain(vitamin("link"), base);
		when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>(Arrays.asList(chain)));
		register(file, "robot", base);
		assertEquals(2, file.getBom().getBomItemCount());
	}

	private CaDoodleFile file() {
		return new CaDoodleFile().setSelf(directory.resolve("project.doodle").toFile());
	}

	private static VitaminLocation vitamin(String name) {
		return new VitaminLocation(true, name, "script", "part.groovy", new TransformNR());
	}

	private static MobileBase base(VitaminLocation vitamin) {
		MobileBase base = mock(MobileBase.class);
		when(base.getVitamins()).thenReturn(new ArrayList<VitaminLocation>(Arrays.asList(vitamin)));
		when(base.getAllDHChains()).thenReturn(new ArrayList<DHParameterKinematics>());
		return base;
	}

	private static DHParameterKinematics chain(VitaminLocation vitamin, MobileBase follower) {
		DHParameterKinematics chain = mock(DHParameterKinematics.class);
		when(chain.getNumberOfLinks()).thenReturn(1);
		when(chain.getVitamins(0)).thenReturn(new ArrayList<VitaminLocation>(Arrays.asList(vitamin)));
		when(chain.getFollowerMobileBase(0)).thenReturn(follower);
		return chain;
	}

	private static void register(CaDoodleFile file, String name, MobileBase base) {
		MobileBaseBuilder builder = mock(MobileBaseBuilder.class);
		when(builder.getMobileBase()).thenReturn(base);
		file.getRobots().put(name, builder);
	}
}
