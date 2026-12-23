package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand;
import dev.bpmcrafters.processengineapi.deploy.DeploymentApi;
import dev.bpmcrafters.processengineapi.deploy.NamedResource;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class OutboxExampleApplication {

  private final DeploymentApi deploymentApi;

  public OutboxExampleApplication(DeploymentApi deploymentApi) {
    this.deploymentApi = deploymentApi;
  }

  public static void main(String[] args) {
    SpringApplication.run(OutboxExampleApplication.class, args);
  }

  @EventListener(ApplicationReadyEvent.class)
  public void deployProcess() {
    deploymentApi.deploy(new DeployBundleCommand(List.of(NamedResource.fromClasspath("outbox-process.bpmn")), null)).join();
  }
}
