package dev.bpmcrafters.processengineapi.adapter.c7.embedded.deploy

import dev.bpmcrafters.processengineapi.adapter.c7.embedded.shared.EngineCommandExecutor
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand
import dev.bpmcrafters.processengineapi.deploy.NamedResource
import org.assertj.core.api.Assertions.assertThat
import org.camunda.bpm.engine.RepositoryService
import org.camunda.bpm.engine.repository.Deployment
import org.camunda.bpm.engine.repository.DeploymentBuilder
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import java.util.*

class DeploymentApiImplTest {

  private val repositoryService: RepositoryService = mock()
  private val deploymentBuilder: DeploymentBuilder = givenDeploymentBuilder()
  private val deploymentApiImpl = DeploymentApiImpl(
    repositoryService = repositoryService,
    commandExecutor = EngineCommandExecutor { it.run() }
  )

  @Test
  fun `empty tenant id was not set`() {
    val deploymentInformation = deploymentApiImpl.deploy(simpleProcessBundle()).get()

    verify(deploymentBuilder, never()).tenantId(any())
    assertThat(deploymentInformation.tenantId).isNull()
  }

  @Test
  fun `duplicate filtering, name and source are not set by default`() {
    deploymentApiImpl.deploy(simpleProcessBundle()).get()

    verify(deploymentBuilder, never()).enableDuplicateFiltering(any())
    verify(deploymentBuilder, never()).name(any())
    verify(deploymentBuilder, never()).source(any())
  }

  @Test
  fun `deploy only on change filters duplicates under a fallback name, because the engine cannot filter unnamed deployments`() {
    val deployOnlyOnChangeApi = DeploymentApiImpl(
      repositoryService = repositoryService,
      commandExecutor = EngineCommandExecutor { it.run() },
      deployOnlyOnChange = true,
    )

    deployOnlyOnChangeApi.deploy(simpleProcessBundle()).get()

    verify(deploymentBuilder).enableDuplicateFiltering(true)
    verify(deploymentBuilder).name("ProcessEngineApiEmbedded")
  }

  @Test
  fun `configured deployment name and source scope the deployment`() {
    val scopedDeploymentApi = DeploymentApiImpl(
      repositoryService = repositoryService,
      commandExecutor = EngineCommandExecutor { it.run() },
      deploymentName = "order-service",
      deploymentSource = "order-service-source",
    )

    scopedDeploymentApi.deploy(simpleProcessBundle()).get()

    verify(deploymentBuilder).name("order-service")
    verify(deploymentBuilder).source("order-service-source")
  }

  @Test
  fun `blank deployment source is not set, because the engine would not filter duplicates of it`() {
    val blankSourceDeploymentApi = DeploymentApiImpl(
      repositoryService = repositoryService,
      commandExecutor = EngineCommandExecutor { it.run() },
      deploymentSource = "",
    )

    blankSourceDeploymentApi.deploy(simpleProcessBundle()).get()

    verify(deploymentBuilder, never()).source(any())
  }

  private fun simpleProcessBundle() = DeployBundleCommand(listOf(NamedResource.fromClasspath("bpmn/simple-process.bpmn")), "")

  private fun givenDeploymentBuilder(): DeploymentBuilder {
    val deploymentBuilder: DeploymentBuilder = mock()
    given(repositoryService.createDeployment()).willReturn(deploymentBuilder)
    val deployment: Deployment = mock()
    given(deploymentBuilder.deploy()).willReturn(deployment)
    given(deployment.tenantId).willReturn(null)
    given(deployment.deploymentTime).willReturn(Date())
    given(deployment.id).willReturn("myDeploymentId")
    return deploymentBuilder
  }
}
