package com.commonwealthrobotics.robot;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.vitamins.VitaminBomManager;
import com.neuronrobotics.sdk.addons.kinematics.VitaminLocation;

final class RobotBomViewModel {
	static final class Row {
		final String type;
		final String size;
		final int quantity;
		final Optional<BigDecimal> unitPrice;
		final Optional<BigDecimal> lineTotal;

		Row(String type, String size, int quantity, Optional<BigDecimal> unitPrice) {
			this.type = type;
			this.size = size;
			this.quantity = quantity;
			this.unitPrice = unitPrice;
			this.lineTotal = unitPrice.map(price -> price.multiply(BigDecimal.valueOf(quantity)));
		}
	}

	private static final class Part {
		final String type;
		final String size;
		final boolean script;

		Part(VitaminLocation vitamin) {
			type = vitamin.getType();
			size = vitamin.getSize();
			script = vitamin.isScript();
		}

		@Override
		public boolean equals(Object other) {
			if (!(other instanceof Part))
				return false;
			Part part = (Part) other;
			return script == part.script && Objects.equals(type, part.type) && Objects.equals(size, part.size);
		}

		@Override
		public int hashCode() {
			return Objects.hash(type, size, script);
		}
	}

	final List<Row> rows;
	final BigDecimal knownSubtotal;
	final Optional<BigDecimal> grandTotal;

	RobotBomViewModel(List<Row> rows) {
		this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
		BigDecimal subtotal = BigDecimal.ZERO;
		boolean complete = true;
		for (Row row : rows) {
			if (row.lineTotal.isPresent())
				subtotal = subtotal.add(row.lineTotal.get());
			else
				complete = false;
		}
		knownSubtotal = subtotal;
		grandTotal = complete ? Optional.of(subtotal) : Optional.empty();
	}

	static RobotBomViewModel load(VitaminBomManager manager, Consumer<Exception> errors) {
		Map<Part, List<VitaminLocation>> groups = new LinkedHashMap<>();
		for (VitaminLocation vitamin : manager.getVitamins())
			groups.computeIfAbsent(new Part(vitamin), key -> new ArrayList<>()).add(vitamin);
		List<Row> rows = new ArrayList<>();
		for (Map.Entry<Part, List<VitaminLocation>> entry : groups.entrySet()) {
			Part part = entry.getKey();
			Optional<BigDecimal> price = Optional.empty();
			if (!part.script) {
				try {
					price = price(manager.getConfiguration(entry.getValue().get(0).getName()).get("price"));
				} catch (Exception failure) {
					errors.accept(failure);
				}
			}
			rows.add(new Row(part.type, part.size, entry.getValue().size(), price));
		}
		rows.sort(Comparator.comparing((Row row) -> row.type).thenComparing(row -> row.size));
		return new RobotBomViewModel(rows);
	}

	static Optional<BigDecimal> price(Object value) {
		if (!(value instanceof Number) && !(value instanceof String))
			return Optional.empty();
		try {
			BigDecimal price = new BigDecimal(value.toString().trim());
			return price.signum() < 0 ? Optional.empty() : Optional.of(price);
		} catch (NumberFormatException invalid) {
			return Optional.empty();
		}
	}
}
