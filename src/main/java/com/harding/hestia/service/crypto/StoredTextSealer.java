package com.harding.hestia.service.crypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Seals the private words that were stored before {@link EncryptedTextConverter}. It runs at each start, because an
 * older server can still write plain text while a deploy replaces it. A sealed value never changes here.
 */
@Component
public class StoredTextSealer implements ApplicationRunner {

    private record Column(String table, String name) {
    }

    private record PlainText(Object id, String text) {
    }

    /** Every column that uses EncryptedTextConverter. */
    private static final List<Column> COLUMNS = List.of(
            new Column("chat_conversation", "title"),
            new Column("chat_message", "text"),
            new Column("chat_reply_step", "text"),
            new Column("incoming_mail", "sender"),
            new Column("incoming_mail", "subject"),
            new Column("mail_access", "detail"),
            new Column("mail_triage", "summary"));

    private static final Logger log = LoggerFactory.getLogger(StoredTextSealer.class);

    private final JdbcTemplate jdbc;
    private final EncryptedTextConverter converter;

    public StoredTextSealer(JdbcTemplate jdbc, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.converter = new EncryptedTextConverter(cipher);
    }

    @Override
    public void run(ApplicationArguments args) {
        COLUMNS.forEach(this::seal);
    }

    private void seal(Column column) {
        List<PlainText> plainTexts = jdbc.query(
                "select id, %2$s from %1$s where %2$s is not null and %2$s not like '%3$s%%'"
                        .formatted(column.table(), column.name(), EncryptedTextConverter.MARK),
                (row, number) -> new PlainText(row.getObject(1), row.getString(2)));
        jdbc.batchUpdate("update %s set %s = ? where id = ?".formatted(column.table(), column.name()),
                plainTexts.stream()
                        .map(plain -> new Object[]{converter.convertToDatabaseColumn(plain.text()), plain.id()})
                        .toList());
        if (!plainTexts.isEmpty()) {
            log.info("Sealed {} values of {}.{}", plainTexts.size(), column.table(), column.name());
        }
    }
}
