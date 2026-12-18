package dev.bpmcrafters.processengineapi.adapter.c7.embedded.deploy

import dev.bpmcrafters.processengineapi.MetaInfo
import dev.bpmcrafters.processengineapi.MetaInfoAware
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.shared.EngineCommandExecutor
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand
import dev.bpmcrafters.processengineapi.deploy.DeploymentApi
import dev.bpmcrafters.processengineapi.deploy.DeploymentInformation
import io.github.oshai.kotlinlogging.KotlinLogging
import org.camunda.bpm.engine.RepositoryService
import org.camunda.bpm.engine.repository.Deployment
import java.util.concurrent.CompletableFuture

private val logger = KotlinLogging.logger {}

// The engine filters duplicates only among deployments of the same name, so unnamed deployments are never filtered.
private const val DUPLICATE_FILTERING_FALLBACK_DEPLOYMENT_NAME = "ProcessEngineApiEmbedded"

/**
 * Implementation for deployment API using repository service.
 */
class DeploymentApiImpl @JvmOverloads constructor(
  private val repositoryService: RepositoryService,
  private val commandExecutor: EngineCommandExecutor,
  private val deployOnlyOnChange: Boolean = false,
  private val deploymentName: String? = null,
  deploymentSource: String? = null,
) : DeploymentApi {

  // The engine compares a blank source as `process application` but stores it as is, so later deployments would never match it.
  private val deploymentSource = deploymentSource?.takeUnless { it.isBlank() }

  override fun deploy(cmd: DeployBundleCommand): CompletableFuture<DeploymentInformation> {
    require(cmd.resources.isNotEmpty()) { "Resources must not be empty, at least one resource must be provided." }
    logger.debug { "PROCESS-ENGINE-C7-EMBEDDED-003: executing a bundle deployment with ${cmd.resources.size} resources." }
    return commandExecutor.execute {
      repositoryService
        .createDeployment()
        .apply {
          cmd.resources.forEach { resource -> this.addInputStream(resource.name, resource.resourceStream) }
          if (deployOnlyOnChange) {
            this.enableDuplicateFiltering(true)
          }
          effectiveDeploymentName()?.let { this.name(it) }
          deploymentSource?.let { this.source(it) }
        }
        .apply {
          if (!cmd.tenantId.isNullOrBlank()) {
            this.tenantId(cmd.tenantId)
          }
        }
        .deploy()
        .toDeploymentInformation()
    }
  }

  private fun effectiveDeploymentName(): String? =
    deploymentName ?: DUPLICATE_FILTERING_FALLBACK_DEPLOYMENT_NAME.takeIf { deployOnlyOnChange }

  private fun Deployment.toDeploymentInformation() = DeploymentInformation(
    deploymentKey = this.id,
    tenantId = this.tenantId,
    deploymentTime = this.deploymentTime.toInstant()
  )

  override fun meta(instance: MetaInfoAware): MetaInfo {
    TODO("Not yet implemented")
  }

}
