package dev.bpmcrafters.processengineapi.adapter.c7.embedded.springboot

import dev.bpmcrafters.processengineapi.adapter.c7.common.serialization.AdapterDataConverter
import dev.bpmcrafters.processengineapi.adapter.c7.common.threading.ThreadContextClassLoaderThreadFactory
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.correlation.CorrelationApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.correlation.SignalApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.decision.EvaluateDecisionApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.deploy.DeploymentApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.process.CachingProcessDefinitionMetaDataResolver
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.process.StartProcessApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.shared.EngineCommandExecutor
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.springboot.schedule.DefaultPullServiceTaskDeliveryMetrics
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.completion.C7ServiceTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.completion.C7UserTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.completion.FailureRetrySupplier
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.completion.LinearMemoryFailureRetrySupplier
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.delivery.pull.EmbeddedPullServiceTaskDeliveryMetrics
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.delivery.pull.NoOpPullServiceTaskDeliveryMetrics
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.modification.C7UserTaskModificationApiImpl
import dev.bpmcrafters.processengineapi.adapter.c7.embedded.task.subscription.C7TaskSubscriptionApiImpl
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi
import dev.bpmcrafters.processengineapi.correlation.SignalApi
import dev.bpmcrafters.processengineapi.decision.EvaluateDecisionApi
import dev.bpmcrafters.processengineapi.deploy.DeploymentApi
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository
import dev.bpmcrafters.processengineapi.impl.task.ObservedServiceTaskCompletionApi
import dev.bpmcrafters.processengineapi.impl.task.ObservedUserTaskCompletionApi
import dev.bpmcrafters.processengineapi.impl.task.SubscriptionRepository
import dev.bpmcrafters.processengineapi.process.StartProcessApi
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.TaskExecutionObserver
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.UserTaskModificationApi
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import io.toolisticon.spring.condition.ConditionalOnMissingQualifiedBean
import jakarta.annotation.PostConstruct
import org.camunda.bpm.engine.*
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Conditional
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private val logger = KotlinLogging.logger {}

/**
 * Registers the BPM Crafters API beans that adapt the in-process Camunda 7 engine services.
 *
 * The class is declared as an auto-configuration because it is listed in
 * `AutoConfiguration.imports`; the adapter enabled condition intentionally applies only to these
 * adapter-facing beans, not to the separate Camunda Spring Boot 4 compatibility configuration.
 */
@AutoConfiguration(
  afterName = [
    "org.springframework.boot.actuate.autoconfigure.metrics.CompositeMeterRegistryAutoConfiguration",
    "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration"
  ]
)
@EnableConfigurationProperties(value = [C7EmbeddedAdapterProperties::class])
@Conditional(C7EmbeddedAdapterEnabledCondition::class)
class C7EmbeddedAdapterAutoConfiguration {

  @PostConstruct
  fun report() {
    logger.debug { "PROCESS-ENGINE-C7-EMBEDDED-200: Configuration of services applied." }
  }

  @Bean
  @ConditionalOnMissingBean
  fun engineCommandExecutor(): EngineCommandExecutor = EngineCommandExecutor()

  @Bean("c7embedded-start-process-api")
  @Qualifier("c7embedded-start-process-api")
  fun startProcessApi(
    runtimeService: RuntimeService,
    repositoryService: RepositoryService,
    commandExecutor: EngineCommandExecutor,
  ): StartProcessApi = StartProcessApiImpl(
    runtimeService = runtimeService,
    repositoryService = repositoryService,
    commandExecutor = commandExecutor,
    processDefinitionMetaDataResolver = CachingProcessDefinitionMetaDataResolver(repositoryService = repositoryService),
  )

  @Bean("c7embedded-task-subscription-api")
  @Qualifier("c7embedded-task-subscription-api")
  fun taskSubscriptionApi(
    subscriptionRepository: SubscriptionRepository,
    observers: ObjectProvider<TaskExecutionObserver>
  ): TaskSubscriptionApi = C7TaskSubscriptionApiImpl(
    subscriptionRepository = subscriptionRepository,
    observers = observers.orderedStream().toList()
  )

  @Bean("c7embedded-correlation-api")
  @Qualifier("c7embedded-correlation-api")
  fun correlationApi(
    runtimeService: RuntimeService,
    commandExecutor: EngineCommandExecutor,
  ): CorrelationApi = CorrelationApiImpl(
    runtimeService = runtimeService,
    commandExecutor = commandExecutor,
  )

  @Bean("c7embedded-signal-api")
  @Qualifier("c7embedded-signal-api")
  fun signalApi(
    runtimeService: RuntimeService,
    commandExecutor: EngineCommandExecutor,
  ): SignalApi = SignalApiImpl(
    runtimeService = runtimeService,
    commandExecutor = commandExecutor,
  )

  @Bean("c7embedded-deployment-api")
  @Qualifier("c7embedded-deployment-api")
  fun deploymentApi(
    repositoryService: RepositoryService,
    commandExecutor: EngineCommandExecutor,
    properties: C7EmbeddedAdapterProperties,
  ): DeploymentApi = DeploymentApiImpl(
    repositoryService = repositoryService,
    commandExecutor = commandExecutor,
    deployOnlyOnChange = properties.deployment.deployOnlyOnChange,
    deploymentName = properties.deployment.name,
    deploymentSource = properties.deployment.source,
  )

  @Bean("c7embedded-user-task-modification-api")
  @Qualifier("c7embedded-user-task-modification-api")
  fun userTaskModificationApi(
    taskService: TaskService,
    commandExecutor: EngineCommandExecutor,
  ): UserTaskModificationApi = C7UserTaskModificationApiImpl(
    taskService = taskService,
    commandExecutor = commandExecutor,
  )

  @Bean("c7embedded-evaluate-decision-api")
  @Qualifier("c7embedded-evaluate-decision-api")
  fun evaluateDecisionApi(
    decisionService: DecisionService,
    dataConverter: AdapterDataConverter,
    commandExecutor: EngineCommandExecutor
  ): EvaluateDecisionApi = EvaluateDecisionApiImpl(
    decisionService = decisionService,
    dataConverter = dataConverter,
    commandExecutor = commandExecutor
  )

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBean(MeterRegistry::class)
  fun defaultEmbeddedPullServiceTaskDeliveryMetrics(registry: MeterRegistry): EmbeddedPullServiceTaskDeliveryMetrics =
    DefaultPullServiceTaskDeliveryMetrics(registry)

  @Bean
  @ConditionalOnMissingBean(EmbeddedPullServiceTaskDeliveryMetrics::class, MeterRegistry::class)
  fun noOpEmbeddedPullServiceTaskDeliveryMetrics(): EmbeddedPullServiceTaskDeliveryMetrics =
    NoOpPullServiceTaskDeliveryMetrics()


  @Bean
  @ConditionalOnMissingBean
  fun subscriptionRepository(): SubscriptionRepository = InMemSubscriptionRepository()

  @Bean("c7embedded-failure-retry-supplier")
  @Qualifier("c7embedded-failure-retry-supplier")
  @ConditionalOnMissingBean
  fun defaultFailureRetrySupplier(c7AdapterProperties: C7EmbeddedAdapterProperties): FailureRetrySupplier {
    return LinearMemoryFailureRetrySupplier(
      retry = c7AdapterProperties.serviceTasks.retries,
      retryTimeout = c7AdapterProperties.serviceTasks.retryTimeoutInSeconds
    )
  }

  @Bean("c7embedded-service-task-completion-api")
  @Qualifier("c7embedded-service-task-completion-api")
  fun serviceTaskCompletionApi(
    externalTaskService: ExternalTaskService,
    subscriptionRepository: SubscriptionRepository,
    c7AdapterProperties: C7EmbeddedAdapterProperties,
    @Qualifier("c7embedded-failure-retry-supplier")
    failureRetrySupplier: FailureRetrySupplier,
    commandExecutor: EngineCommandExecutor,
    observers: ObjectProvider<TaskExecutionObserver>
  ): ServiceTaskCompletionApi {
    val completionApi = C7ServiceTaskCompletionApiImpl(
      workerId = c7AdapterProperties.serviceTasks.workerId,
      externalTaskService = externalTaskService,
      subscriptionRepository = subscriptionRepository,
      failureRetrySupplier = failureRetrySupplier,
      commandExecutor = commandExecutor,
    )
    return if (observers.orderedStream().findAny().isEmpty) {
      completionApi
    } else {
      ObservedServiceTaskCompletionApi(completionApi, observers.orderedStream().toList())
    }
  }

  @Bean("c7embedded-user-task-completion-api")
  @Qualifier("c7embedded-user-task-completion-api")
  fun userTaskCompletionApi(
    taskService: TaskService,
    subscriptionRepository: SubscriptionRepository,
    commandExecutor: EngineCommandExecutor,
    observers: ObjectProvider<TaskExecutionObserver>
  ): UserTaskCompletionApi {
    val completionApi = C7UserTaskCompletionApiImpl(
      taskService = taskService,
      subscriptionRepository = subscriptionRepository,
      commandExecutor = commandExecutor,
    )
    return if (observers.orderedStream().findAny().isEmpty) {
      completionApi
    } else {
      ObservedUserTaskCompletionApi(completionApi, observers.orderedStream().toList())
    }
  }

  /**
   * Creates a default fixed thread pool for 10 threads used for process engine worker executions.
   * This one is used for pull-strategies only.
   */
  @Bean("c7embedded-service-task-worker-executor")
  @ConditionalOnMissingQualifiedBean(beanClass = ThreadPoolExecutor::class, qualifier = "c7embedded-service-task-worker-executor")
  @Qualifier("c7embedded-service-task-worker-executor")
  fun serviceTaskWorkerExecutor(): ThreadPoolExecutor = ThreadPoolExecutor(
    10,
    10,
    0L, TimeUnit.MILLISECONDS,
    LinkedBlockingQueue(),
    ThreadContextClassLoaderThreadFactory(C7EmbeddedAdapterAutoConfiguration::class.java.classLoader),
  )

  /**
   * Creates a default fixed thread pool for 10 threads used for process engine worker executions.
   * This one is used for pull-strategies and async event listener execution.
   */
  @Bean("c7embedded-user-task-worker-executor")
  @ConditionalOnMissingQualifiedBean(beanClass = ExecutorService::class, qualifier = "c7embedded-user-task-worker-executor")
  @Qualifier("c7embedded-user-task-worker-executor")
  fun userTaskWorkerExecutor(): ExecutorService = Executors.newFixedThreadPool(
    10,
    ThreadContextClassLoaderThreadFactory(C7EmbeddedAdapterAutoConfiguration::class.java.classLoader),
  )

}
