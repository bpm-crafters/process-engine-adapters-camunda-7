package dev.bpmcrafters.processengineapi.adapter.c7.remote.springboot

import dev.bpmcrafters.processengineapi.CommonRestrictions.PROCESS_INSTANCE_ID
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import dev.bpmcrafters.processengineapi.lifecycle.TaskSubscriptionRegistrationContext
import dev.bpmcrafters.processengineapi.process.StartProcessByDefinitionCmd
import dev.bpmcrafters.processengineapi.task.SubscribeForTaskCmd
import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.task.TaskTerminationHandler
import dev.bpmcrafters.processengineapi.task.TaskType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS

@ActiveProfiles("itest-subscribed")
@Import(C7RemoteLifecycleSubscribedITest.WorkerConfiguration::class)
class C7RemoteLifecycleSubscribedITest : AbstractC7RemoteApiITestBase() {

  @Autowired
  lateinit var deliveredTask: CompletableFuture<TaskInformation>

  @Test
  fun `delivers external tasks to subscriptions registered during application startup`() {
    val process = myProcessTestHelper.getStartProcessApi()
      .startProcess(StartProcessByDefinitionCmd(KEY, emptyMap()))
      .get(10, SECONDS)

    assertThat(deliveredTask.get(10, SECONDS).meta[PROCESS_INSTANCE_ID]).isEqualTo(process.instanceId)
  }

  @TestConfiguration(proxyBeanMethods = false)
  class WorkerConfiguration {

    @Bean
    fun deliveredTask(lifecycle: ProcessApplicationLifecycle): CompletableFuture<TaskInformation> {
      val deliveredTask = CompletableFuture<TaskInformation>()
      lifecycle.registerParticipant(ProcessApplicationPhase.SUBSCRIPTION_REGISTRATION) { context ->
        (context as TaskSubscriptionRegistrationContext).getTaskSubscriptionApi().subscribeForTask(
          SubscribeForTaskCmd(
            restrictions = emptyMap(),
            taskType = TaskType.EXTERNAL,
            taskDescriptionKey = EXTERNAL_TASK,
            action = { task, _ -> deliveredTask.complete(task) },
            termination = TaskTerminationHandler { }
          )
        ).get(10, SECONDS)
      }
      return deliveredTask
    }
  }
}
