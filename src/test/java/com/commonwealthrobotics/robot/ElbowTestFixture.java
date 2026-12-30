package com.commonwealthrobotics.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleOperation;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.ModifyLimb;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Cube;

final class ElbowTestFixture implements AutoCloseable {
	final DHParameterKinematics limb;
	final CaDoodleFile file = new CaDoodleFile();
	final MobileBase base = new MobileBase();
	final MobileBaseCadManager cad = mock(MobileBaseCadManager.class);
	final CSG part = new Cube(1).toCSG().setName("limb-part");
	final Path output;

	ElbowTestFixture(int links) throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new File("src/test/resources/robot-options/defaultarm.xml"));
		for (String tag : new String[]{"cadEngine", "kinematics"}) {
			NodeList nodes = document.getElementsByTagName(tag);
			while (nodes.getLength() > 0)
				nodes.item(0).getParentNode().removeChild(nodes.item(0));
		}
		Element appendage = (Element) document.getElementsByTagName("appendage").item(0);
		NodeList linkNodes = appendage.getElementsByTagName("link");
		while (linkNodes.getLength() > links)
			appendage.removeChild(linkNodes.item(linkNodes.getLength() - 1));
		while (linkNodes.getLength() < links) {
			Element extra = (Element) linkNodes.item(2).cloneNode(true);
			extra.getElementsByTagName("name").item(0).setTextContent("tool" + linkNodes.getLength());
			extra.getElementsByTagName("index").item(0).setTextContent(Integer.toString(linkNodes.getLength()));
			extra.getElementsByTagName("Radius").item(0).setTextContent("30");
			extra.getElementsByTagName("Theta").item(0).setTextContent("20");
			appendage.appendChild(extra);
		}
		for (String tag : new String[]{"scale", "staticOffset", "lowerLimit", "upperLimit"}) {
			String value = tag.equals("scale")
					? "1"
					: tag.equals("staticOffset") ? "0" : tag.equals("lowerLimit") ? "-180" : "180";
			NodeList nodes = document.getElementsByTagName(tag);
			for (int i = 0; i < nodes.getLength(); i++)
				nodes.item(i).setTextContent(value);
		}
		limb = new DHParameterKinematics(null, appendage);
		limb.setScriptingName("leg");
		limb.setRobotToFiducialTransform(new TransformNR(15, 4, -8, new RotationNR(13, 21, -37)));
		limb.setGlobalToFiducialTransform(new TransformNR(-30, 80, 12, new RotationNR(-12, 9, 44)));
		limb.connect();
		limb.setDesiredJointSpaceVector(new double[links], 0);
		Files.createDirectories(new File("build").toPath());
		output = Files.createTempDirectory(new File("build").toPath(), "elbow-edit-");
		file.setSelf(output.resolve("history.doodle").toFile());
		base.setGitSelfSource(new String[]{output.toAbsolutePath().toString(), "robot.xml"});
		base.getAppendages().add(limb);
		com.neuronrobotics.bowlerstudio.scripting.cadoodle.robot.RobotBodyTransforms.setRootFrame(base,
				limb.getFiducialToGlobalTransform().copy());
		MobileBaseBuilder builder = new MobileBaseBuilder(file.getCsgDBinstance(), base) {
			@Override
			public MobileBaseCadManager getCadManager() {
				return cad;
			}
		};
		builder.setXmlName("robot.xml");
		file.getRobots().put("robot", builder);
		part.setLimbName("leg");
		part.setMobileBaseName("robot");
		when(cad.generateCad(file.getCsgDBinstance(), limb))
				.thenAnswer(call -> new ArrayList<>(Collections.singletonList(new Cube(2).toCSG())));
		CaDoodleOperation creation = new CaDoodleOperation() {
			@Override
			public String getType() {
				return "test limb";
			}

			@Override
			public List<CSG> process(List<CSG> incoming) {
				return Collections.singletonList(part);
			}

			@Override
			public List<String> getNamesAddedInThisOperation() {
				return Collections.singletonList(part.getName());
			}
		};
		creation.setCaDoodleFile(file);
		file.getOperations().add(creation);
		file.setCurrentIndex(1);
	}

	TransformNR tip() {
		return limb.forwardOffset(limb.forwardKinematics(limb.getCurrentJointSpaceTarget()));
	}

	ModifyLimb begin() {
		return new ModifyLimb().setLimb(limb).setNames(Collections.singletonList(part.getName()));
	}

	void process(ModifyLimb operation) {
		operation.setCaDoodleFile(file);
		operation.setBuilderName("robot");
		file.getOperations().add(operation);
		operation.setUndo(false);
		operation.process(Collections.singletonList(part));
		file.setCurrentIndex(file.getCurrentIndex() + 1);
	}

	static void assertPosition(TransformNR expected, TransformNR actual) {
		assertEquals(expected.getX(), actual.getX(), 1e-7);
		assertEquals(expected.getY(), actual.getY(), 1e-7);
		assertEquals(expected.getZ(), actual.getZ(), 1e-7);
	}

	@Override
	public void close() throws Exception {
		limb.disconnect();
		base.disconnect();
		try (Stream<Path> paths = Files.walk(output)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList()))
				Files.deleteIfExists(path);
		}
	}
}
