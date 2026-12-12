package br.com.bugdetective.project.application;

public interface RevisionReader {
    Head read(String directory);

    record Head(String revision, String branch) {}
}
