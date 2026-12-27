package com.commonwealthrobotics.robot;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import com.neuronrobotics.bowlerstudio.creature.MobileBaseBuilder;
import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.CaDoodleFile;
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics;
import com.neuronrobotics.sdk.addons.kinematics.MobileBase;

final class RobotScriptCatalog {
	static final class Script {
		final String type;
		final String owner;
		final Optional<String> filename;
		final Optional<Callable<File>> source;

		Script(String type, String owner, Optional<String> filename, Optional<Callable<File>> source) {
			this.type = type;
			this.owner = owner == null ? "" : owner;
			this.filename = filename;
			this.source = source;
		}

		File resolve() throws Exception {
			File file = source.orElseThrow(() -> new IOException("Script is unavailable")).call();
			if (file == null || !file.isFile())
				throw new IOException("Script file is unavailable: " + file);
			return file;
		}
	}

	static final class ScriptFile {
		final List<Script> scripts;
		final Optional<File> file;

		ScriptFile(List<Script> scripts, Optional<File> file) {
			this.scripts = Collections.unmodifiableList(new ArrayList<>(scripts));
			this.file = file;
		}

		boolean canOpen() {
			return file.isPresent() || scripts.get(0).source.isPresent();
		}

		File resolve() throws Exception {
			if (!file.isPresent())
				return scripts.get(0).resolve();
			if (!file.get().isFile())
				throw new IOException("Script file is unavailable: " + file.get());
			return file.get();
		}
	}

	static List<ScriptFile> resolveAndGroup(List<Script> scripts, Consumer<Exception> errors) {
		List<ScriptFile> files = new ArrayList<>();
		for (Script script : scripts) {
			Optional<File> resolved = Optional.empty();
			if (script.source.isPresent()) {
				try {
					resolved = Optional.of(script.resolve().getCanonicalFile());
				} catch (Exception failure) {
					errors.accept(failure);
				}
			}
			files.add(new ScriptFile(Collections.singletonList(script), resolved));
		}
		return groupFiles(files, errors);
	}

	static List<ScriptFile> groupFiles(List<ScriptFile> candidates, Consumer<Exception> errors) {
		List<ScriptFile> files = new ArrayList<>();
		for (ScriptFile candidate : candidates) {
			int matching = -1;
			if (candidate.file.isPresent()) {
				for (int i = 0; i < files.size(); i++) {
					Optional<File> existing = files.get(i).file;
					if (!existing.isPresent())
						continue;
					try {
						if (existing.get().equals(candidate.file.get())
								|| Files.isSameFile(existing.get().toPath(), candidate.file.get().toPath())) {
							matching = i;
							break;
						}
					} catch (Exception failure) {
						errors.accept(failure);
					}
				}
			}
			if (matching < 0) {
				files.add(candidate);
			} else {
				ScriptFile existing = files.get(matching);
				List<Script> references = new ArrayList<>(existing.scripts);
				references.addAll(candidate.scripts);
				files.set(matching, new ScriptFile(references, existing.file));
			}
		}
		return files;
	}

	static List<Script> collect(CaDoodleFile project, MobileBaseBuilder builder, Consumer<Exception> errors) {
		List<Script> scripts = new ArrayList<>();
		try {
			File controller = builder.getControllerScript(project);
			if (controller == null || !controller.isFile())
				throw new IOException("Controller script is unavailable");
			scripts.add(new Script("controller", "", Optional.of(controller.getName()), Optional.of(() -> controller)));
		} catch (Exception failure) {
			errors.accept(failure);
			scripts.add(unavailable("controller", ""));
		}
		Set<MobileBase> visited = Collections.newSetFromMap(new IdentityHashMap<MobileBase, Boolean>());
		collectBase(builder.getMobileBase(), scripts, visited);
		for (String type : new String[]{"cad", "walking", "ik"}) {
			if (scripts.stream().noneMatch(script -> script.type.equals(type)))
				scripts.add(unavailable(type, ""));
		}
		return scripts;
	}

	private static void collectBase(MobileBase base, List<Script> scripts, Set<MobileBase> visited) {
		if (base == null || !visited.add(base))
			return;
		scripts.add(git("cad", base.getScriptingName(), base.getGitCadEngine()));
		scripts.add(git("walking", base.getScriptingName(), base.getGitWalkingEngine()));
		for (String name : base.getParallelGroupNames())
			scripts.add(git("cad", name, base.getParallelGroup(name).getGitCadToolEngine()));
		for (DHParameterKinematics limb : base.getAllDHChains()) {
			scripts.add(git("cad", limb.getScriptingName(), limb.getGitCadEngine()));
			scripts.add(git("ik", limb.getScriptingName(), limb.getGitDhEngine()));
			for (int i = 0; i < limb.getNumberOfLinks(); i++)
				collectBase(limb.getFollowerMobileBase(i), scripts, visited);
		}
	}

	static Script git(String type, String owner, String[] reference) {
		if (reference == null || reference.length < 2 || reference[0] == null || reference[0].trim().isEmpty()
				|| reference[1] == null || reference[1].trim().isEmpty())
			return unavailable(type, owner);
		String repository = reference[0];
		String path = reference[1];
		return new Script(type, owner, Optional.of(path),
				Optional.of(() -> ScriptingEngine.fileFromGit(repository, path)));
	}

	private static Script unavailable(String type, String owner) {
		return new Script(type, owner, Optional.empty(), Optional.empty());
	}
}
