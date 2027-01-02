package com.neuronrobotics.bowlerstudio;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.commonwealthrobotics.JavaFxTest;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TablePosition;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

class NewVitaminWizardDocumentationTest extends JavaFxTest {
	@Test
	void numericSampleSizeRemainsFlatStringMetadata() throws Exception {
		withCatalog((type, catalog) -> {
			catalog.get("meta").put("illustrationSize", "608");
			catalog.get("meta").put("scriptGit", "https://example.com/repository.git");
			catalog.get("meta").put("scriptFile", "part.groovy");
			catalog.get("meta").put("actuator", "false");
			catalog.get("meta").put("shaft", "true");
			assertEquals("608", Vitamins.getMeta(type).get("illustrationSize"));
			assertEquals("608", Vitamins.getConfigurationRW(type, "meta").get("illustrationSize"));
			Vitamins.setParameter(type, "meta", "illustrationSize", "625");
			assertEquals("625", Vitamins.getMeta(type).get("illustrationSize"));
			assertEquals("625", VitaminDocumentation.sampleSize(Vitamins.getMeta(type)).get());
			JsonObject roundTrip = new JsonParser().parse(Vitamins.makeJson(type)).getAsJsonObject()
					.getAsJsonObject("meta");
			assertTrue(roundTrip.getAsJsonPrimitive("illustrationSize").isString());
			assertEquals("625", roundTrip.get("illustrationSize").getAsString());
			for (String key : new String[]{"scriptGit", "scriptFile", "actuator", "shaft"})
				assertEquals(catalog.get("meta").get(key), roundTrip.get(key).getAsString());
		});
	}

	@Test
	void descriptionsAndVirtualCellReuseKeepRawKeysWithoutLeakingTooltips() throws Exception {
		withCatalog((type, catalog) -> {
			TableView<MeasurmentConfig> table = new TableView<>();
			TableColumn<MeasurmentConfig, String> names = new TableColumn<>();
			table.getColumns().add(names);
			table.getItems().add(new MeasurmentConfig("diameter", type, "source-size"));
			table.getItems().add(new MeasurmentConfig("Diameter", type, "source-size"));
			VitaminMeasurementNameCell cell = new VitaminMeasurementNameCell();
			cell.updateTableView(table);
			cell.updateTableColumn(names);
			cell.updateIndex(0);
			cell.updateItem("diameter", false);
			assertEquals("diameter", cell.getText());
			assertEquals("Outside diameter in millimeters.", cell.getTooltip().getText());
			cell.updateIndex(1);
			cell.updateItem("Diameter", false);
			assertEquals("Diameter", cell.getText());
			assertNull(cell.getTooltip());
			cell.updateIndex(0);
			cell.updateItem("diameter", false);
			assertNotNull(cell.getTooltip());
			cell.updateItem(null, true);
			assertNull(cell.getTooltip());
			assertNull(cell.getText());
		});
	}

	@Test
	void wrappingPreservesControlsAndCloneEditingUsesOriginalTable() throws Exception {
		withCatalog((type, catalog) -> {
			NewVitaminWizardController controller = new NewVitaminWizardController();
			TableView<MeasurmentConfig> table = new TableView<>();
			TableColumn<MeasurmentConfig, String> names = new TableColumn<>();
			TableColumn<MeasurmentConfig, String> values = new TableColumn<>();
			table.getColumns().addAll(names, values);
			Button addMeasurement = new Button();
			Button confirm = new Button();
			VBox container = new VBox(table, addMeasurement, confirm);
			VBox.setVgrow(table, Priority.ALWAYS);
			AnchorPane pane = new AnchorPane(container);
			AnchorPane.setBottomAnchor(container, 0.0);
			AnchorPane.setTopAnchor(container, 0.0);
			inject(controller, "measurmentsTable", table);
			inject(controller, "nameColumn", names);
			inject(controller, "measurmentColumn", values);
			inject(controller, "measurmentPane", pane);
			inject(controller, "sizePane", new AnchorPane());
			inject(controller, "typePane", new AnchorPane());
			inject(controller, "editExisting", new CheckBox());
			inject(controller, "newSizeField", new TextField("cloned_size"));
			RadioButton existing = new RadioButton();
			existing.setSelected(true);
			inject(controller, "existingTypeRadio", existing);
			inject(controller, "newTypeRadio", new RadioButton());
			ComboBox<String> sizes = new ComboBox<>();
			sizes.getItems().add("source-size");
			sizes.getSelectionModel().selectFirst();
			inject(controller, "sizeComboBox", sizes);
			controller.installMeasurementDocumentation();
			assertSame(table, ((HBox) container.getChildren().get(0)).getChildren().get(0));
			assertSame(addMeasurement, container.getChildren().get(1));
			assertSame(confirm, container.getChildren().get(2));
			assertEquals(Priority.ALWAYS, VBox.getVgrow(container.getChildren().get(0)));
			assertEquals(0.0, AnchorPane.getTopAnchor(container));
			assertEquals(0.0, AnchorPane.getBottomAnchor(container));
			assertTrue(table.getMinWidth() >= 320);
			controller.onConfirmSize(new ActionEvent());
			Map<String, Object> clone = catalog.get("cloned_size");
			assertNotSame(catalog.get("source-size"), clone);
			assertEquals(8.0, clone.get("diameter"));
			int row = -1;
			for (int index = 0; index < table.getItems().size(); index++) {
				if (table.getItems().get(index).getKey().equals("diameter"))
					row = index;
			}
			assertTrue(row >= 0);
			assertEquals("Outside diameter in millimeters.", table.getItems().get(row).getDescription().get());
			TablePosition<MeasurmentConfig, String> position = new TablePosition<>(table, row, values);
			values.getOnEditCommit()
					.handle(new TableColumn.CellEditEvent<>(table, position, TableColumn.editCommitEvent(), "12.5"));
			assertEquals(12.5, clone.get("diameter"));
			assertEquals(8.0, catalog.get("source-size").get("diameter"));
			assertFalse(names.isEditable());
			assertTrue(values.isEditable());
		});
	}

	private interface CatalogAction {
		void run(String type, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> catalog) throws Exception;
	}

	private static void withCatalog(CatalogAction action) throws Exception {
		FutureTask<Void> task = new FutureTask<>(() -> {
			String type = "wizard-documentation-test-" + UUID.randomUUID();
			ConcurrentHashMap<String, Object> metadata = new ConcurrentHashMap<>();
			metadata.put("diameter", "Outside diameter in millimeters.");
			ConcurrentHashMap<String, Object> source = new ConcurrentHashMap<>();
			source.put("diameter", 8.0);
			source.put("Diameter", 9.0);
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
			databases.put(type, catalog);
			try {
				typeField.set(null, type);
				action.run(type, catalog);
			} finally {
				typeField.set(null, previousType);
				sizeField.set(null, previousSize);
				databases.remove(type);
			}
			return null;
		});
		Platform.runLater(task);
		task.get(15, TimeUnit.SECONDS);
	}

	private static Field controllerField(String name) throws NoSuchFieldException {
		Field field = NewVitaminWizardController.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void inject(NewVitaminWizardController controller, String name, Object value) throws Exception {
		controllerField(name).set(controller, value);
	}
}
