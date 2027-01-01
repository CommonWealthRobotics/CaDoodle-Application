package com.commonwealthrobotics.controls;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

import com.commonwealthrobotics.controls.SelectionSession.MeshHolder;
import com.neuronrobotics.bowlerstudio.physics.CaDoodlePhysicsDisplay;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

import eu.mihosoft.vrl.v3d.CSG;
import javafx.scene.transform.Affine;

/** Routes simulation poses to CaDoodle's displayed meshes and their overlays. */
public final class SelectionPhysicsDisplay implements CaDoodlePhysicsDisplay {
	private final SelectionSession session;
	private final BiConsumer<MobileBase, TransformNR> basePoses;
	private final Map<MeshHolder, Affine> bindings = new IdentityHashMap<>();

	public SelectionPhysicsDisplay(SelectionSession session) {
		this(session, (base, pose) -> {
		});
	}

	public SelectionPhysicsDisplay(SelectionSession session, BiConsumer<MobileBase, TransformNR> basePoses) {
		this.session = Objects.requireNonNull(session, "session");
		this.basePoses = Objects.requireNonNull(basePoses, "basePoses");
	}

	@Override
	public void updateBasePose(MobileBase base, TransformNR pose) {
		basePoses.accept(base, pose);
	}

	@Override
	public void bind(CSG part, Affine pose) {
		MeshHolder holder = session.getMeshes().get(part);
		if (holder == null)
			throw new IllegalStateException("No displayed mesh for physics part: " + part.getName());
		holder.setPhysicsTransform(pose);
		bindings.put(holder, pose);
	}

	@Override
	public void clear() {
		for (Map.Entry<MeshHolder, Affine> entry : bindings.entrySet())
			entry.getKey().clearPhysicsTransform(entry.getValue());
		bindings.clear();
	}
}
