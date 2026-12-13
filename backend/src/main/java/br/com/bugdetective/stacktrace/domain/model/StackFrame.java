package br.com.bugdetective.stacktrace.domain.model;

import java.util.Objects;

public record StackFrame(int position, int traceLine, String moduleName, String className,
                         String methodName, Location location, SourceReference source, Integer markerLine) {
    public enum Location { SOURCE, NATIVE, UNKNOWN }
    public enum Origin { EXPLICIT, RECONSTRUCTED }

    public StackFrame {
        Objects.requireNonNull(location);
        if (position < 1 || traceLine < 1 || (markerLine != null && markerLine <= traceLine)
                || className == null || className.isBlank() || methodName == null || methodName.isBlank()
                || (moduleName != null && moduleName.isBlank()) || (location == Location.SOURCE) != (source != null)) {
            throw new IllegalArgumentException("Frame inválido.");
        }
    }

    public String packageName() {
        int separator = className.lastIndexOf('.');
        return separator < 0 ? null : className.substring(0, separator);
    }

    public String simpleClassName() {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    // traceLine identifica a linha explícita original, mesmo após várias reconstruções.
    public StackFrame reconstruct(int newPosition, int marker) {
        return new StackFrame(newPosition, traceLine, moduleName, className, methodName, location, source, marker);
    }

    public Origin origin() {
        return markerLine == null ? Origin.EXPLICIT : Origin.RECONSTRUCTED;
    }

    @Override
    public String toString() {
        return "StackFrame[position=" + position + ", traceLine=" + traceLine + ", origin=" + origin() + "]";
    }
}
