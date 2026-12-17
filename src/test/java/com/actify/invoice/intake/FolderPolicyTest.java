package com.actify.invoice.intake;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that a folder upload accepts PDFs directly inside the selected folder and skips deeper
 * paths.
 */
class FolderPolicyTest {

    @Test
    void topLevelFilesAreAcceptedAndSubFolderFilesAreNot() {
        assertThat(BatchIntakeService.isInSubFolder(null)).isFalse();
        assertThat(BatchIntakeService.isInSubFolder("")).isFalse();
        assertThat(BatchIntakeService.isInSubFolder("invoice.pdf")).isFalse();
        assertThat(BatchIntakeService.isInSubFolder("October/invoice.pdf")).isFalse();
        assertThat(BatchIntakeService.isInSubFolder("/October/invoice.pdf")).isFalse();
        assertThat(BatchIntakeService.isInSubFolder("October/archive/invoice.pdf")).isTrue();
        assertThat(BatchIntakeService.isInSubFolder("October\\archive\\invoice.pdf")).isTrue();
    }
}
