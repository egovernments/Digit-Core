package org.egov.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.egov.domain.model.AuthenticatedUser;
import org.egov.domain.model.Message;
import org.egov.domain.model.MessageIdentity;
import org.egov.domain.model.Tenant;
import org.egov.domain.service.MessageService;
import org.egov.web.contract.UpsertMessagesEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.BatchMessageListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies queued localisation upserts.
 *
 * <p>Follows the egov-persister pattern: a plain {@link BatchMessageListener} wired into a
 * programmatically built container (see {@code LocalizationConsumerConfig}), not an
 * annotated listener.
 *
 * <p>The container runs ONE consumer thread, so however many campaigns upsert at once,
 * exactly one batch is in the database at a time. That is what fixes the 23505 race:
 * concurrent writers of the same (tenant, locale, module, code) previously both passed the
 * existence check, both inserted, and the loser's whole chunk was rejected with a 400 -
 * losing messages silently.
 *
 * <p>The DB work is unchanged: this calls the same {@link MessageService#upsert} the
 * synchronous controller calls, so behaviour including the cache bust is identical.
 */
@Component
@ConditionalOnProperty(name = "localization.upsert.async.enabled", havingValue = "true")
public class LocalizationUpsertListener implements BatchMessageListener<String, Object> {

	private static final Logger log = LoggerFactory.getLogger(LocalizationUpsertListener.class);

	private final MessageService messageService;
	private final ObjectMapper objectMapper;
	/** ObjectProvider breaks the cycle: the config that builds the template consumes this bean. */
	private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplate;

	public LocalizationUpsertListener(MessageService messageService, ObjectMapper objectMapper,
			ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplate) {
		this.messageService = messageService;
		this.objectMapper = objectMapper;
		this.kafkaTemplate = kafkaTemplate;
	}

	@Override
	public void onMessage(List<ConsumerRecord<String, Object>> records) {
		long start = System.currentTimeMillis();
		int applied = 0;
		int failed = 0;
		int expired = 0;
		for (ConsumerRecord<String, Object> record : records) {
			// Every record is handled on its own, so one bad record cannot fail, delay or
			// re-run the other records of the poll, and the queue keeps moving. A failed
			// record is NOT acked as OK: its caller gets an error reply and writes directly,
			// so no write is lost behind a 200. Safe to apply again later because upsert is
			// idempotent on the (tenantid, locale, module, code) unique constraint.
			try {
				UpsertMessagesEvent event = toEvent(record.value());
				if (isExpired(event)) {
					// The caller timed out and wrote directly; applying this now could put an
					// old text over a newer one. Nobody is waiting, so no reply.
					expired++;
					log.warn("Skipping expired queued localisation upsert: key={} deadline={}", record.key(),
							event.getDeadlineMs());
					continue;
				}
				applyOne(event);
				applied++;
				// Tell the waiting caller the write is COMMITTED. Sent only after applyOne
				// returns, so the reply cannot outrun the transaction.
				reply(record, "OK");
			} catch (Exception e) {
				failed++;
				log.error("Queued localisation upsert failed: key={}", record.key(), e);
				reply(record, "ERROR: " + e.getClass().getSimpleName() + ": " + abbreviate(e.getMessage()));
			}
		}
		log.info("Applied queued localisation upserts: records={} ok={} failed={} expired={} in {}ms",
				records.size(), applied, failed, expired, System.currentTimeMillis() - start);
	}

	private UpsertMessagesEvent toEvent(Object value) {
		// A payload that could not be deserialised arrives as null (ErrorHandlingDeserializer).
		UpsertMessagesEvent event = value == null ? null : objectMapper.convertValue(value, UpsertMessagesEvent.class);
		if (event == null) {
			throw new IllegalArgumentException("Queued localisation upsert could not be read");
		}
		return event;
	}

	private boolean isExpired(UpsertMessagesEvent event) {
		return event.getDeadlineMs() != null && System.currentTimeMillis() > event.getDeadlineMs();
	}

	private static String abbreviate(String text) {
		return text == null || text.length() <= 200 ? text : text.substring(0, 200);
	}

	/**
	 * Sends the completion signal back to the producer that is holding the HTTP request
	 * open.
	 *
	 * <p>This is deliberately done BY HAND rather than with {@code @SendTo}: that
	 * annotation only works on an {@code @KafkaListener}, and this service uses a
	 * programmatically built container (the egov-persister pattern). Reading the reply
	 * topic and correlation id off the record and publishing the answer gives the same
	 * request-reply semantics with no annotated listener.
	 *
	 * <p>Why it matters: without it an HTTP 200 would mean QUEUED, not committed, and every
	 * caller that reads its own write back would be racing the consumer. boundary-management
	 * polls for up to LOCALISATION_VERIFY_TIMEOUT_MS (30 s) and, on expiry, silently marks
	 * the campaign localisationIncomplete. That race is a function of data volume, so no
	 * timeout value fixes it - removing the race does.
	 */
	private void reply(ConsumerRecord<String, Object> record, String outcome) {
		Header replyTopic = record.headers().lastHeader(KafkaHeaders.REPLY_TOPIC);
		if (replyTopic == null) {
			return; // fire-and-forget caller; nothing is waiting
		}
		try {
			Header correlation = record.headers().lastHeader(KafkaHeaders.CORRELATION_ID);
			String topic = new String(replyTopic.value(), StandardCharsets.UTF_8);
			ProducerRecord<String, Object> out = new ProducerRecord<>(topic, null, record.key(), outcome);
			if (correlation != null) {
				out.headers().add(KafkaHeaders.CORRELATION_ID, correlation.value());
			}
			kafkaTemplate.getIfAvailable().send(out);
		} catch (Exception e) {
			// The write is already done (or failed); a lost reply only makes the caller time out and write directly.
			log.warn("Could not send the reply for queued localisation upsert key={}: {}", record.key(), e.toString());
		}
	}

	private void applyOne(UpsertMessagesEvent event) {
		if (event.getMessages() == null || event.getMessages().isEmpty()) {
			return;
		}
		Tenant tenant = new Tenant(event.getTenantId());
		List<Message> domainMessages = new ArrayList<>(event.getMessages().size());
		for (UpsertMessagesEvent.MessagePayload m : event.getMessages()) {
			domainMessages.add(Message.builder().message(m.getMessage())
					.messageIdentity(MessageIdentity.builder().code(m.getCode()).module(m.getModule())
							.locale(m.getLocale()).tenant(tenant).build())
					.build());
		}
		messageService.upsert(tenant, domainMessages, resolveUser(event));
	}

	/** Rebuilds the same user the synchronous path recorded, so audit columns are unchanged. */
	private AuthenticatedUser resolveUser(UpsertMessagesEvent event) {
		if (event.getRequestInfo() != null && event.getRequestInfo().getUserInfo() != null
				&& event.getRequestInfo().getUserInfo().getId() != null) {
			return new AuthenticatedUser(event.getRequestInfo().getUserInfo().getId());
		}
		throw new IllegalStateException("Queued localisation upsert carried no user id");
	}
}
