package dev.bpmcrafters.processengineapi.adapter.c7.remote.deploy

import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand
import dev.bpmcrafters.processengineapi.deploy.NamedResource
import org.camunda.community.rest.client.api.DeploymentApiClient
import org.camunda.community.rest.client.model.DeploymentWithDefinitionsDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.http.ResponseEntity
import java.time.OffsetDateTime

internal class DeploymentApiImplTest {

  private val deploymentApiClient: DeploymentApiClient = mock()

  @BeforeEach
  fun givenEngineAcceptsDeployment() {
    whenever(deploymentApiClient.createDeployment(anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any()))
      .thenReturn(ResponseEntity.ok(DeploymentWithDefinitionsDto().apply {
        id = "myDeploymentId"
        deploymentTime = OffsetDateTime.now()
      }))
  }

  @Test
  fun `deploys whole bundle with duplicate filtering under the default name by default`() {
    DeploymentApiImpl(deploymentApiClient).deploy(simpleProcessBundle()).get()

    verify(deploymentApiClient).createDeployment(isNull(), isNull(), eq(false), eq(true), eq("ProcessEngineApiRemote"), isNull(), any())
  }

  @Test
  fun `deploy only on change deploys changed resources only`() {
    DeploymentApiImpl(deploymentApiClient, deployOnlyOnChange = true).deploy(simpleProcessBundle()).get()

    verify(deploymentApiClient).createDeployment(isNull(), isNull(), eq(true), eq(true), eq("ProcessEngineApiRemote"), isNull(), any())
  }

  @Test
  fun `configured deployment name and source scope the deployment`() {
    DeploymentApiImpl(
      deploymentApiClient,
      deploymentName = "order-service",
      deploymentSource = "order-service-source",
    ).deploy(simpleProcessBundle()).get()

    verify(deploymentApiClient).createDeployment(isNull(), eq("order-service-source"), eq(false), eq(true), eq("order-service"), isNull(), any())
  }

  @Test
  fun `blank deployment source is not sent, because the engine would not filter duplicates of it`() {
    DeploymentApiImpl(deploymentApiClient, deploymentSource = "").deploy(simpleProcessBundle()).get()

    verify(deploymentApiClient).createDeployment(isNull(), isNull(), eq(false), eq(true), eq("ProcessEngineApiRemote"), isNull(), any())
  }

  private fun simpleProcessBundle() = DeployBundleCommand(listOf(NamedResource("simple-process.bpmn", "<definitions/>".byteInputStream())), "")
}
