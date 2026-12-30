package com.commonwealthrobotics.robot;

import java.util.Optional;

import com.neuronrobotics.sdk.addons.kinematics.DHLink;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.DhLinkType;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;

/** Absolute two-link edits in the elevation joint's plane; downstream links remain unchanged. */
final class LimbElbowGeometry {
	private static final double EPS = 1e-7;
	private final DHParameterKinematics limb;
	private final TransformNR plane;
	private final TransformNR tip;
	private final TransformNR startingElbow;
	private final double[] joints;
	private final double radius2, radius3, theta2, theta3;
	private final double tailX, tailY;
	private final double elbowAxisSign;
	private TransformNR elbow;

	static Optional<LimbElbowGeometry> capture(DHParameterKinematics limb) {
		if (limb.getNumberOfLinks() < 3)
			return Optional.empty();
		DHLink upper = limb.getDhLink(1), lower = limb.getDhLink(2);
		if (upper.getLinkType() != DhLinkType.ROTORY || lower.getLinkType() != DhLinkType.ROTORY
				|| Math.abs(upper.getDelta()) > EPS || Math.abs(lower.getDelta()) > EPS
				|| Math.abs(Math.sin(upper.getAlpha())) > EPS || upper.getRadius() <= EPS || lower.getRadius() <= EPS)
			return Optional.empty();
		LimbElbowGeometry geometry = new LimbElbowGeometry(limb);
		TransformNR localTip = geometry.plane.inverse().times(geometry.tip);
		return Math.abs(localTip.getZ()) <= EPS ? Optional.of(geometry) : Optional.empty();
	}

	private LimbElbowGeometry(DHParameterKinematics limb) {
		this.limb = limb;
		joints = limb.getCurrentJointSpaceTarget().clone();
		DHLink upper = limb.getDhLink(1), lower = limb.getDhLink(2);
		radius2 = upper.getRadius();
		radius3 = lower.getRadius();
		theta2 = upper.getTheta();
		theta3 = lower.getTheta();
		elbowAxisSign = Math.cos(upper.getAlpha());
		plane = limb.forwardOffset(step(limb, 0, joints[0]));
		TransformNR upperFrame = plane.times(step(limb, 1, joints[1]));
		startingElbow = position(upperFrame);
		elbow = startingElbow.copy();
		tip = limb.forwardOffset(limb.forwardKinematics(joints));
		TransformNR lowerFrame = upperFrame.times(step(limb, 2, joints[2]));
		TransformNR tail = lowerFrame.inverse().times(tip);
		// Rx(alpha3) rotates the downstream translation before theta3 is applied
		tailX = tail.getX();
		tailY = Math.cos(lower.getAlpha()) * tail.getY() - Math.sin(lower.getAlpha()) * tail.getZ();
	}

	private static TransformNR step(DHParameterKinematics limb, int index, double joint) {
		double value = limb.getLinkConfiguration(index).isPrismatic() ? joint : Math.toRadians(joint);
		return new TransformNR(limb.getDhLink(index).DhStep(value));
	}

	/** Rejects impossible and collapsed segments before changing any live DH values. */
	boolean preview(TransformNR worldPoint) {
		TransformNR local = plane.inverse().times(worldPoint);
		double x = local.getX(), y = local.getY();
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(local.getZ()))
			return false;
		double upperRadius = Math.hypot(x, y);
		if (upperRadius <= EPS)
			return false;
		double upperAngle = Math.atan2(y, x);
		TransformNR localTip = plane.inverse().times(tip);
		double dx = localTip.getX() - x, dy = localTip.getY() - y;
		double lx = Math.cos(upperAngle) * dx + Math.sin(upperAngle) * dy;
		double ly = elbowAxisSign * (-Math.sin(upperAngle) * dx + Math.cos(upperAngle) * dy);
		double squared = lx * lx + ly * ly - tailY * tailY;
		if (squared <= EPS * EPS)
			return false;
		// Preserve the captured branch, including a tool extending behind link 3
		double along = Math.copySign(Math.sqrt(squared), radius3 + tailX);
		double lowerRadius = along - tailX;
		if (lowerRadius <= EPS || !Double.isFinite(lowerRadius))
			return false;
		double lowerAngle = Math.atan2(ly, lx) - Math.atan2(tailY, along);
		DHLink upper = limb.getDhLink(1), lower = limb.getDhLink(2);
		upper.setRadius(upperRadius);
		lower.setRadius(lowerRadius);
		upper.setTheta(near(upperAngle - Math.toRadians(joints[1]), theta2));
		lower.setTheta(near(lowerAngle - Math.toRadians(joints[2]), theta3));
		elbow = plane.times(new TransformNR(x, y, 0));
		limb.forwardKinematics(joints);
		return true;
	}

	private static double near(double angle, double original) {
		return original + Math.atan2(Math.sin(angle - original), Math.cos(angle - original));
	}

	void restore() {
		limb.getDhLink(1).setRadius(radius2);
		limb.getDhLink(2).setRadius(radius3);
		limb.getDhLink(1).setTheta(theta2);
		limb.getDhLink(2).setTheta(theta3);
		elbow = startingElbow.copy();
		limb.forwardKinematics(joints);
	}

	boolean isChanged() {
		return Math.abs(limb.getDhLink(1).getRadius() - radius2) > EPS
				|| Math.abs(limb.getDhLink(2).getRadius() - radius3) > EPS
				|| Math.abs(limb.getDhLink(1).getTheta() - theta2) > EPS
				|| Math.abs(limb.getDhLink(2).getTheta() - theta3) > EPS;
	}

	TransformNR getPlaneToWorld() {
		return plane.copy();
	}

	TransformNR getShoulderWorld() {
		return position(plane);
	}

	TransformNR getElbowWorld() {
		return elbow.copy();
	}

	TransformNR getTipWorld() {
		return position(tip);
	}

	double getUpperLength() {
		return distance(getShoulderWorld(), elbow);
	}

	double getLowerLength() {
		return distance(elbow, tip);
	}

	private static TransformNR position(TransformNR point) {
		return new TransformNR(point.getX(), point.getY(), point.getZ());
	}

	private static double distance(TransformNR a, TransformNR b) {
		return Math.sqrt(
				Math.pow(a.getX() - b.getX(), 2) + Math.pow(a.getY() - b.getY(), 2) + Math.pow(a.getZ() - b.getZ(), 2));
	}
}
