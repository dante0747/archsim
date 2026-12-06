package io.archsim.app.projects;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.UpgradeChange;

/**
 * A project with its design, as the editor opens it.
 *
 * @param id the project's id
 * @param name its name
 * @param description what it is for, if said
 * @param revision how many times it was saved
 * @param createdAt when it was made
 * @param updatedAt when it was last saved
 * @param nodeCount how many parts its design has
 * @param scenarioCount how many scenarios its design has
 * @param document the design
 * @param upgrades what upgrading the design the request carried to the current schema
 * changed (ADR-0139); left out of the JSON when empty, as it is for a project read
 */
public record ProjectView(String id, String name, @Nullable String description, int revision, Instant createdAt,
		Instant updatedAt, int nodeCount, int scenarioCount, ObjectNode document,
		@JsonInclude(Include.NON_EMPTY) List<UpgradeChange> upgrades) {

	public ProjectView {
		upgrades = List.copyOf(upgrades);
	}

	static ProjectView of(Project project) {
		ProjectSummary summary = ProjectSummary.of(project);
		return new ProjectView(summary.id(), summary.name(), summary.description(), summary.revision(),
				summary.createdAt(), summary.updatedAt(), summary.nodeCount(), summary.scenarioCount(),
				project.document(), List.of());
	}

	/**
	 * The project as made or saved from a design that upgrading changed.
	 * @param changes each value the upgrade changed
	 * @return the project with them
	 */
	ProjectView withUpgrades(List<UpgradeChange> changes) {
		return new ProjectView(this.id, this.name, this.description, this.revision, this.createdAt, this.updatedAt,
				this.nodeCount, this.scenarioCount, this.document, changes);
	}

}
