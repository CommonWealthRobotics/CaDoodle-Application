package com.neuronrobotics.bowlerstudio.scripting.cadoodle;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.commonwealthrobotics.JavaFxTest;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.neuronrobotics.bowlerstudio.creature.RobotKinematicFrames;
import com.neuronrobotics.bowlerstudio.physics.TransformFactory;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import com.neuronrobotics.sdk.common.BowlerAbstractDevice;
import com.neuronrobotics.sdk.common.DeviceManager;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;
import javafx.scene.transform.Affine;
import javafx.scene.transform.MatrixType;

class FrozenSnapshotModelTest extends JavaFxTest {
	private static final Gson JSON = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
	private final String prefix = "frozen-test-" + UUID.randomUUID() + "-";

	@AfterEach
	void disconnectOwnedDevices() {
		for (String name : new ArrayList<>(DeviceManager.listConnectedDevice())) {
			if (name.startsWith(prefix)) {
				BowlerAbstractDevice device = (BowlerAbstractDevice) DeviceManager.getSpecificDevice(name);
				if (device == null)
					continue;
				try {
					device.disconnect();
				} finally {
					DeviceManager.remove(device);
				}
			}
		}
	}

	@Test
	void snapshotXmlPreservesGlobalPoseWhileOrdinaryXmlNormalizesIt() throws Exception {
		MobileBase original = new MobileBase();
		TransformNR global = new TransformNR(123, -45, 67);
		TransformNR local = new TransformNR(3, 4, 5);
		original.setGlobalToFiducialTransform(global, false);
		original.setRobotToFiducialTransform(local);
		String snapshot = withoutScripts(original.getSnapshotXml());
		FrozenRobotFramesTest.assertPose(global, original.getFiducialToGlobalTransform());
		MobileBase loaded = MobileBase.fromXmlSnapshot(stream(snapshot));
		FrozenRobotFramesTest.assertPose(global, loaded.getFiducialToGlobalTransform());
		FrozenRobotFramesTest.assertPose(local, loaded.getRobotToFiducialTransform());
		MobileBase ordinary = MobileBase.fromXmlSnapshot(stream(withoutScripts(original.getXml())));
		FrozenRobotFramesTest.assertPose(new TransformNR(), ordinary.getFiducialToGlobalTransform());
		FrozenRobotFramesTest.assertPose(local, ordinary.getRobotToFiducialTransform());
		FrozenRobotFramesTest.assertPose(global, original.getFiducialToGlobalTransform());
	}

	@Test
	void snapshotXmlIgnoresCachedChainsAtEveryFollowerLevelThenOrdinaryXmlReusesThem() throws Exception {
		MobileBase original = new MobileBase();
		DHParameterKinematics arm = arm("arm"), childArm = arm("child"), grandchildArm = arm("grandchild");
		MobileBase child = new MobileBase(), grandchild = new MobileBase();
		original.getAppendages().add(arm);
		child.getAppendages().add(childArm);
		grandchild.getAppendages().add(grandchildArm);
		arm.getDhLink(0).setSlaveMobileBase(child);
		childArm.getDhLink(0).setSlaveMobileBase(grandchild);
		TransformNR global = new TransformNR(123, -45, 67);
		original.setGlobalToFiducialTransform(global, false);
		String xml = withoutScripts(original.getSnapshotXml());
		for (DHParameterKinematics limb : new DHParameterKinematics[]{arm, childArm, grandchildArm}) {
			DeviceManager.addConnection(limb, limb.getScriptingName());
			limb.getDhLink(0).setRadius(777);
		}
		MobileBase loaded = MobileBase.fromXmlSnapshot(stream(xml));
		DHParameterKinematics loadedArm = loaded.getAllDHChains().get(0);
		DHParameterKinematics loadedChild = loadedArm.getSlaveMobileBase(0).getAllDHChains().get(0);
		DHParameterKinematics loadedGrandchild = loadedChild.getSlaveMobileBase(0).getAllDHChains().get(0);
		assertNotSame(arm, loadedArm);
		assertNotSame(childArm, loadedChild);
		assertNotSame(grandchildArm, loadedGrandchild);
		for (DHParameterKinematics limb : new DHParameterKinematics[]{loadedArm, loadedChild, loadedGrandchild})
			assertEquals(60, limb.getDhLink(0).getRadius(), 0);
		FrozenRobotFramesTest.assertPose(global, loaded.getFiducialToGlobalTransform());
		for (DHParameterKinematics limb : new DHParameterKinematics[]{arm, childArm, grandchildArm})
			assertSame(limb, DeviceManager.getSpecificDevice(DHParameterKinematics.class, limb.getScriptingName()));
		assertSame(arm, new MobileBase(stream(xml)).getAllDHChains().get(0));
		String uncachedRoot = xml.replace(prefix + "arm", prefix + "uncached-arm");
		MobileBase ordinary = new MobileBase(stream(uncachedRoot));
		assertSame(childArm, ordinary.getAllDHChains().get(0).getSlaveMobileBase(0).getAllDHChains().get(0));
		String uncachedParents = uncachedRoot.replace(prefix + "child", prefix + "uncached-child");
		MobileBase ordinaryGrandchild = new MobileBase(stream(uncachedParents));
		assertSame(grandchildArm, ordinaryGrandchild.getAllDHChains().get(0).getSlaveMobileBase(0).getAllDHChains()
				.get(0).getSlaveMobileBase(0).getAllDHChains().get(0));
	}

	@Test
	void restoredBindingsUseChangedXmlModelsRatherThanCapturedWorldPoses() throws Exception {
		MobileBase source = new MobileBase();
		DHParameterKinematics arm = arm("current-model");
		source.getAppendages().add(arm);
		source.setGlobalToFiducialTransform(new TransformNR(10, 20, 30), false);
		FrozenRobotFramesTest.onFX(() -> RobotKinematicFrames.initialize(source));
		CSG body = new Cube(1).toCSG().setName("body").setManipulator((Affine) source.getRootListener());
		CSG link = new Cube(1).toCSG().setName("link")
				.setManipulator((Affine) arm.getAbstractLink(0).getGlobalPositionListener());
		double[] captured = link.getManipulator().toArray(MatrixType.MT_3D_3x4);
		FrozenRobotFrames mapping = JSON.fromJson(JSON.toJson(
				FrozenRobotFrames.capture(Collections.singletonMap("robot", source), Arrays.asList(body, link))),
				FrozenRobotFrames.class);
		MobileBase target = MobileBase.fromXmlSnapshot(stream(withoutScripts(source.getSnapshotXml())));
		DHParameterKinematics targetArm = target.getAllDHChains().get(0);
		assertNotSame(arm, targetArm);
		target.setGlobalToFiducialTransform(new TransformNR(300, -50, 80), false);
		targetArm.getDhLink(0).setRadius(91);
		TransformNR bodyPose = target.getFiducialToGlobalTransform().times(target.getRobotToFiducialTransform());
		TransformNR linkPose = targetArm.getChain().getChainInFrame(targetArm.getCurrentJointSpaceVector(),
				bodyPose.times(targetArm.getRobotToFiducialTransform())).get(0);
		Affine expectedBody = new Affine(), expectedLink = new Affine();
		TransformFactory.nrToAffine(bodyPose, expectedBody);
		TransformFactory.nrToAffine(linkPose, expectedLink);
		FrozenRobotFramesTest
				.onFX(() -> mapping.restore(Collections.singletonMap("robot", target), Arrays.asList(link, body)));
		assertSame(target.getRootListener(), body.getManipulator());
		assertSame(targetArm.getAbstractLink(0).getGlobalPositionListener(), link.getManipulator());
		assertSame(targetArm.getDhLink(0).getListener(), link.getManipulator());
		assertArrayEquals(expectedBody.toArray(MatrixType.MT_3D_3x4),
				body.getManipulator().toArray(MatrixType.MT_3D_3x4), 1e-8);
		assertArrayEquals(expectedLink.toArray(MatrixType.MT_3D_3x4),
				link.getManipulator().toArray(MatrixType.MT_3D_3x4), 1e-8);
		assertFalse(Arrays.equals(captured, link.getManipulator().toArray(MatrixType.MT_3D_3x4)));
		assertEquals(91, targetArm.getDhLink(0).getRadius(), 0);
		FrozenRobotFramesTest.assertPose(new TransformNR(300, -50, 80), target.getFiducialToGlobalTransform());
	}

	private DHParameterKinematics arm(String suffix) throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
		removeScripts(document);
		NodeList links = document.getElementsByTagName("link");
		while (links.getLength() > 1)
			links.item(1).getParentNode().removeChild(links.item(1));
		document.getElementsByTagName("deviceName").item(0).setTextContent(prefix + "pid-" + suffix);
		DHParameterKinematics result = new DHParameterKinematics(null,
				(Element) document.getElementsByTagName("appendage").item(0));
		result.setScriptingName(prefix + suffix);
		return result;
	}

	private static ByteArrayInputStream stream(String xml) {
		return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
	}

	private static String withoutScripts(String xml) throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream(xml));
		removeScripts(document);
		StringWriter writer = new StringWriter();
		TransformerFactory.newInstance().newTransformer().transform(new DOMSource(document), new StreamResult(writer));
		return writer.toString();
	}

	private static void removeScripts(Document document) {
		for (String tag : new String[]{"cadEngine", "kinematics"}) {
			NodeList nodes = document.getElementsByTagName(tag);
			while (nodes.getLength() > 0)
				nodes.item(0).getParentNode().removeChild(nodes.item(0));
		}
	}
}
