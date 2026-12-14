package org.eqasim.core.misc;

import org.matsim.core.config.CommandLine;

/** Reads an optional road-preparation switch, rejecting unrecognised values. */
public final class BooleanOption {
	private BooleanOption() {}

	public static boolean read(CommandLine command, String key) throws CommandLine.ConfigurationException {
		String value = command.getOption(key).orElse("false");
		if ("true".equalsIgnoreCase(value)) {
			return true;
		}
		if ("false".equalsIgnoreCase(value)) {
			return false;
		}
		throw new IllegalArgumentException("--" + key + " expects true or false, got: " + value);
	}
}
