package io.archsim.benchmarks;

import java.util.Optional;

import io.archsim.benchmarks.campaign.Campaign;
import io.archsim.benchmarks.campaign.CampaignMachine;
import io.archsim.benchmarks.campaign.CampaignTools;
import io.archsim.benchmarks.campaign.Prediction;
import io.archsim.benchmarks.campaign.Seals;
import io.archsim.benchmarks.consistency.CalibrationCheck;
import io.archsim.benchmarks.designs.Simulations;
import io.archsim.benchmarks.history.GitRepository;
import io.archsim.benchmarks.inputs.ModelInputs;
import io.archsim.benchmarks.machine.MachineFit;
import io.archsim.benchmarks.provenance.EngineBuild;
import io.archsim.benchmarks.provenance.MachineName;
import io.archsim.benchmarks.provenance.Provenance;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.engine.version.EngineVersions;

/**
 * The campaign a stack's command runs: the engine in this process for the inputs, the
 * predictions and the calibration checks, the seals that guard the held-out experiments,
 * and the machine that runs the stacks on Docker.
 */
final class DockerCampaign {

	private DockerCampaign() {
	}

	/**
	 * The campaign, from what the harness works with.
	 * @param setup what the harness works with
	 * @return the campaign
	 */
	static Campaign of(HarnessSetup setup) {
		RepositoryLayout layout = setup.layout();
		GitRepository git = new GitRepository(layout.root());
		Provenance provenance = new Provenance(git, MachineName.of(setup.environment()),
				EngineBuild.current().orElse(null));
		Simulations simulations = Simulations.onTheEngine();
		// one host machine for the predictions and the seal that checks it
		Optional<MachineFit> machine = setup.machine();
		// each calibration check is stamped as its run's predictions are: with the
		// provenance read as it is made
		CalibrationCheck check = CalibrationCheck.on(simulations,
				() -> new CheckStamp(EngineVersions.ENGINE, provenance.of(), setup.log().clock()));
		CampaignTools tools = new CampaignTools(new ModelInputs(simulations, machine.orElse(null)),
				new Prediction(simulations, layout.kneeRange(), provenance::of, setup.log()), check,
				layout.k6Summaries(), setup.log());
		Seals seals = Seals.of(layout.engines(), git, machine.map(MachineFit::digest).orElse(null));
		// each seal reads the provenance afresh, as run.py did:
		// a campaign runs for hours
		return new Campaign(setup.instruments(), tools, (experiment) -> seals.of(experiment, provenance.of()),
				new CampaignMachine(layout, setup.environment(), setup.processes(), setup.log()));
	}

}
