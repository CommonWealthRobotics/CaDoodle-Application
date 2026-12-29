package com.neuronrobotics.bowlerstudio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.AnchorPane;

class NewVitaminWizardMotorDefaultsTest extends JavaFxTest {
	@Test
	void cloningLegacyActuatorInitializesGainsFromCopiedRatingsBeforeReturning() throws Exception {
		assertCloneGains(motorRatings(), 6e-6, 2.4 / 12.0 / 80.0 / 80.0);
	}

	@Test
	void cloningActuatorPreservesCustomSourceGains() throws Exception {
		ConcurrentHashMap<String, Object> source = motorRatings();
		source.put("Kp", 0.00021);
		source.put("Kv", 0.00037);
		assertCloneGains(source, 0.00021, 0.00037);
	}

	private static ConcurrentHashMap<String, Object> motorRatings() {
		ConcurrentHashMap<String, Object> source = new ConcurrentHashMap<>();
		source.put("MaxTorqueNewtonmeters", 2.4);
		source.put("MaxFreeSpeedRadPerSec", 12.0);
		source.put("GearRatio", 80.0);
		return source;
	}

	private static void assertCloneGains(ConcurrentHashMap<String, Object> source, double kp, double kv)
			throws Exception {
		FutureTask<Void> confirmation = new FutureTask<>(() -> {
			String type = "wizard-motor-test-" + UUID.randomUUID();
			ConcurrentHashMap<String, Object> metadata = new ConcurrentHashMap<>();
			metadata.put("actuator", "true");
			ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> catalog = new ConcurrentHashMap<>();
			catalog.put("meta", metadata);
			catalog.put("source-size", source);
			Field databaseField = Vitamins.class.getDeclaredField("databaseSet");
			databaseField.setAccessible(true);
			@SuppressWarnings("unchecked")
			Map<String, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> databases = (Map<String, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>>) databaseField
					.get(null);
			Field typeField = controllerField("typeOfVitaminString");
			Field sizeField = controllerField("sizeOfVitaminString");
			Object previousType = typeField.get(null);
			Object previousSize = sizeField.get(null);
			ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> previousCatalog = databases.put(type, catalog);
			try {
				typeField.set(null, type);
				NewVitaminWizardController controller = new NewVitaminWizardController();
				inject(controller, "editExisting", new CheckBox());
				inject(controller, "newSizeField", new TextField("cloned_size"));
				ComboBox<String> sizes = new ComboBox<>();
				sizes.getItems().add("source-size");
				sizes.getSelectionModel().select("source-size");
				inject(controller, "sizeComboBox", sizes);
				RadioButton existingType = new RadioButton();
				existingType.setSelected(true);
				inject(controller, "existingTypeRadio", existingType);
				inject(controller, "newTypeRadio", new RadioButton());
				inject(controller, "nameColumn", new TableColumn<MeasurmentConfig, String>());
				inject(controller, "measurmentColumn", new TableColumn<MeasurmentConfig, String>());
				inject(controller, "measurmentsTable", new TableView<MeasurmentConfig>());
				inject(controller, "sizePane", new AnchorPane());
				inject(controller, "typePane", new AnchorPane());
				inject(controller, "measurmentPane", new AnchorPane());

				controller.onConfirmSize(new ActionEvent());

				Map<String, Object> clone = catalog.get("cloned_size");
				assertNotNull(clone);
				assertNotSame(source, clone);
				assertEquals(2.4, clone.get("MaxTorqueNewtonmeters"));
				assertEquals(12.0, clone.get("MaxFreeSpeedRadPerSec"));
				assertEquals(80.0, clone.get("GearRatio"));
				assertEquals(kp, clone.get("Kp"));
				assertEquals(kv, clone.get("Kv"));
				assertEquals(0.001, clone.get("massKg"));
				assertEquals("dShaft", clone.get("shaftType"));
				assertEquals(kp, source.get("Kp"));
				assertEquals(kv, source.get("Kv"));
			} finally {
				typeField.set(null, previousType);
				sizeField.set(null, previousSize);
				if (previousCatalog == null)
					databases.remove(type);
				else
					databases.put(type, previousCatalog);
			}
			return null;
		});
		Platform.runLater(confirmation);
		confirmation.get(15, TimeUnit.SECONDS);
	}

	private static Field controllerField(String name) throws NoSuchFieldException {
		Field field = NewVitaminWizardController.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void inject(NewVitaminWizardController controller, String name, Object value)
			throws ReflectiveOperationException {
		controllerField(name).set(controller, value);
	}
}
