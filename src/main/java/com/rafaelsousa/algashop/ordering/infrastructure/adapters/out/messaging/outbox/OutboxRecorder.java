package com.rafaelsousa.algashop.ordering.infrastructure.adapters.out.messaging.outbox;

import com.rafaelsousa.algashop.ordering.infrastructure.adapters.out.persistence.outbox.OutboxMessageRepository;

import com.rafaelsousa.algashop.ordering.infrastructure.config.kafka.KafkaConfig;
import lombok.RequiredArgsConstructor;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "algashop.messaging.outbox.enabled", havingValue = "true")
public class OutboxRecorder {
    private final OutboxMessageRepository outboxMessageRepository;
    private final JacksonJsonSerializer<Object> outboxJsonSerializer;
    private final OutboxProperties outboxProperties;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(OutboxDraft draft) {
        Object message = draft.payload();
        RecordHeaders headers = new RecordHeaders();
        String channelName = draft.channelName();
        String aggregateId = draft.aggregateId();
        String correlationId = draft.correlationId();
        String replyTopic = draft.replyTopic();

        byte[] payload = outboxJsonSerializer.serialize(channelName, headers, message);

        String eventType = readMessageType(headers, message);

        if (payload != null) {
            OutboxMessage outboxMessage =
                    OutboxMessage.builder()
                            .channelName(channelName)
                            .aggregateId(aggregateId)
                            .correlationId(correlationId)
                            .replyTopic(replyTopic)
                            .payload(new String(payload, StandardCharsets.UTF_8))
                            .messageType(eventType)
                            .build();

            outboxMessageRepository.save(outboxMessage);

            if (outboxProperties.isDeleteAfterRecord()) {
                outboxMessageRepository.deleteMessage(outboxMessage.getId());
            }

            log.info(
                    "Recorder {} on outbox: channel={} | aggregateId={} | id={}",
                    message.getClass().getSimpleName(),
                    channelName,
                    aggregateId,
                    outboxMessage.getId());
        }
    }

    private String readMessageType(RecordHeaders headers, Object message) {
        Header typeId = headers.lastHeader(KafkaConfig.TYPE_ID_HEADER);

        if (typeId == null) return message.getClass().getName();

        return new String(typeId.value(), StandardCharsets.UTF_8);
    }
}
