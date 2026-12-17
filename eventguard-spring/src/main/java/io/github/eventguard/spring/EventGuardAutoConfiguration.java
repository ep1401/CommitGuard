package io.github.eventguard.spring;

import io.github.eventguard.Checkpoint;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.util.ClassUtils;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.adapter.RecordMessagingMessageListenerAdapter;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ReflectionUtils;

@AutoConfiguration
@Profile("eventguard & !prod & !production")
@ConditionalOnProperty(name = "eventguard.enabled", havingValue = "true")
public class EventGuardAutoConfiguration {
    @Bean
    SmartLifecycle eventGuardPreflight(ApplicationContext context) {
        return new SmartLifecycle() {
            private boolean running;
            @Override public int getPhase() { return Integer.MIN_VALUE; }
            @Override public boolean isRunning() { return running; }
            @Override public void stop() { running = false; }

            @Override
            public void start() {
                if (!running) {
                    // A lifecycle dependency on the registry would start its containers first.
                    install(context, context.getBean(KafkaListenerEndpointRegistry.class));
                    running = true;
                }
            }
        };
    }

    static void managedEnvironment(java.util.Map<String, String> env) {
        if (!"true".equals(env.get("EVENTGUARD_ENABLED"))
                || !env.getOrDefault("CONTROL", "").matches("http://host\\.testcontainers\\.internal:[0-9]{1,5}")
                || !Set.of("first", "replay").contains(env.getOrDefault("ROLE", ""))) {
            throw unsupported("Missing managed test environment");
        }
        for (String key : Set.of("TOKEN", "RUN_ID", "INCARNATION")) {
            if (!env.getOrDefault(key, "").matches("[0-9a-f-]{36}")) {
                throw unsupported("Missing test identity " + key);
            }
            UUID.fromString(env.get(key));
        }
    }

    static void requireManagedServices(Object bootstrap, String jdbc) {
        if (!("broker:19092".equals(bootstrap) || java.util.List.of("broker:19092").equals(bootstrap))
                || !"jdbc:postgresql://db:5432/test".equals(jdbc)) {
            throw unsupported("Use only the managed Kafka and PostgreSQL endpoints");
        }
    }

    private static IllegalStateException unsupported(String reason) {
        System.err.println("EVENTGUARD_UNSUPPORTED " + reason);
        return new IllegalStateException("EVENTGUARD_UNSUPPORTED " + reason);
    }

    private static void install(ApplicationContext context, KafkaListenerEndpointRegistry registry) {
        managedEnvironment(System.getenv());
        var containers = registry.getListenerContainers();
        if (containers.size() != 1 || !(containers.iterator().next() instanceof ConcurrentMessageListenerContainer<?, ?> c)
                || c.isRunning()) {
            throw unsupported("Expected one stopped concurrent listener container");
        }
        var props = c.getContainerProperties();
        String run = System.getenv("RUN_ID");
        if (!Arrays.equals(props.getTopics(), new String[]{run}) || !run.equals(c.getGroupId())
                || props.getAdviceChain().length != 0 || c.getRecordInterceptor() != null
                || props.getKafkaAwareTransactionManager() != null) {
            throw unsupported("Require isolated topic and group without existing advice or container transactions");
        }
        var factories = context.getBeansOfType(ConsumerFactory.class);
        if (factories.size() != 1) {
            throw unsupported("Expected one consumer factory");
        }
        var config = factories.values().iterator().next().getConfigurationProperties();
        Object bootstrap = props.getKafkaConsumerProperties().getOrDefault("bootstrap.servers",
                config.get("bootstrap.servers"));
        requireManagedServices(bootstrap, context.getEnvironment().getProperty("spring.datasource.url"));
        Object auto = props.getKafkaConsumerProperties().getOrDefault("enable.auto.commit", config.get("enable.auto.commit"));
        var managers = context.getBeansOfType(TransactionManager.class);
        var sources = context.getBeansOfType(DataSource.class);
        var manager = managers.size() == 1 && managers.values().iterator().next() instanceof DataSourceTransactionManager m
                ? m : null;
        var listener = props.getMessageListener();
        var declarations = new Declarations();
        for (String name : context.getBeanNamesForAnnotation(Component.class)) {
            Class<?> type = context.getType(name, false);
            if (type != null) declarations.inspect(ClassUtils.getUserClass(type), managers.keySet());
        }
        boolean required = context.getBeansOfType(TransactionTemplate.class).values().stream()
                .allMatch(t -> t.getPropagationBehavior() == Propagation.REQUIRED.value());
        var settings = new Compatibility.Settings("false".equalsIgnoreCase(String.valueOf(auto)),
                props.getAckMode(), props.isSyncCommits(), listener instanceof RecordMessagingMessageListenerAdapter<?, ?>,
                c.getConcurrency(), props.isAsyncAcks() || declarations.async
                        || listener instanceof RecordMessagingMessageListenerAdapter<?, ?> a && a.isAsyncReplies(),
                managers.size(), manager != null && sources.size() == 1 && !declarations.wrongManager
                        && manager.getDataSource() == sources.values().iterator().next(),
                manager != null && manager.getTransactionSynchronization()
                        != AbstractPlatformTransactionManager.SYNCHRONIZATION_NEVER,
                required && declarations.required);
        var result = Compatibility.check(settings);
        if (!result.compatible() || manager == null) {
            throw unsupported(String.join(", ", result.unsupported()));
        }
        var observer = new CommitObserver((record, attempt) -> Checkpoint.springCommit(
                record.topic(), record.partition(), record.offset(), (String) record.key(), attempt));
        manager.addListener(observer);
        props.setAdviceChain(observer);
        System.out.println("EVENTGUARD_COMPATIBLE RECORD JDBC");
        result.warnings().forEach(warning -> System.out.println("EVENTGUARD_WARNING " + warning));
    }

    static final class Declarations {
        boolean async;
        boolean wrongManager;
        boolean required = true;

        void inspect(Class<?> type, Set<String> managers) {
            boolean service = AnnotatedElementUtils.hasAnnotation(type, Service.class);
            ReflectionUtils.doWithMethods(type, method -> {
                if (service || AnnotatedElementUtils.hasAnnotation(method, KafkaListener.class)) {
                    async |= AnnotatedElementUtils.hasAnnotation(type, Async.class)
                            || AnnotatedElementUtils.hasAnnotation(method, Async.class);
                    var tx = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);
                    if (tx == null) tx = AnnotatedElementUtils.findMergedAnnotation(type, Transactional.class);
                    if (tx != null) {
                        required &= tx.propagation() == Propagation.REQUIRED;
                        wrongManager |= !tx.transactionManager().isBlank() && !managers.contains(tx.transactionManager());
                    }
                }
            }, ReflectionUtils.USER_DECLARED_METHODS);
        }
    }
}
