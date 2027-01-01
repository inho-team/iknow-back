package example.storage.mybatis;

import example.domain.Note;
import example.domain.NoteSearch;
import example.domain.NoteStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.lock.Versioned;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;
import run.iknow.back.search.SearchRequest;

@Mapper
public interface NoteMapper extends NoteStore {
    @Override
    @Insert(
            """
            INSERT INTO example_note (id, topic, created_by, created_at, updated_by, updated_at)
            VALUES (#{note.id}, #{note.topic}, #{stamp.actor}, #{stamp.at}, #{stamp.actor}, #{stamp.at})
            """)
    void insert(@Param("note") Note note, @Param("stamp") AuditStamp stamp);

    record NoteRow(long id, String topic, long version) {}

    record DeletionRow(String actor, Instant at, long version) {}

    @Select("SELECT id, topic, version FROM example_note WHERE id = #{id} AND deleted = FALSE")
    Optional<NoteRow> readNote(@Param("id") Long id);

    @Select(
            "SELECT updated_by AS actor, updated_at AS at_time, version FROM example_note WHERE id = #{id} AND deleted = TRUE")
    @ConstructorArgs({
        @Arg(column = "actor", javaType = String.class),
        @Arg(column = "at_time", javaType = Instant.class),
        @Arg(column = "version", javaType = long.class)
    })
    Optional<DeletionRow> readDeletion(@Param("id") Long id);

    @Override
    default Optional<Versioned<Note>> findVersioned(Long id) {
        return readNote(id).map(row -> new Versioned<>(new Note(row.id(), row.topic()), row.version()));
    }

    @Override
    default Optional<Versioned<AuditStamp>> findVersionedDeletion(Long id) {
        return readDeletion(id).map(row -> new Versioned<>(new AuditStamp(row.actor(), row.at()), row.version()));
    }

    @Override
    default Optional<AuditStamp> findDeletionById(Long id) {
        return findVersionedDeletion(id).map(Versioned::value);
    }

    String EDIT_SQL =
            """
            UPDATE example_note SET topic = #{note.topic}, updated_by = #{stamp.actor}, updated_at = #{stamp.at}, version = version + 1
            WHERE id = #{note.id} AND deleted = FALSE AND updated_at <= #{stamp.at}
            """;

    @Override
    @Update(EDIT_SQL)
    boolean update(@Param("note") Note note, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(EDIT_SQL + " AND version = #{expected}")
    boolean updateIfVersion(
            @Param("note") Note note, @Param("expected") long expectedVersion, @Param("stamp") AuditStamp stamp);

    String DELETE_SQL =
            """
            UPDATE example_note SET deleted = TRUE, updated_by = #{stamp.actor}, updated_at = #{stamp.at}, version = version + 1
            WHERE id = #{id} AND deleted = FALSE AND updated_at <= #{stamp.at}
            """;

    @Override
    @Update(DELETE_SQL)
    boolean softDelete(@Param("id") Long id, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(DELETE_SQL + " AND version = #{expected}")
    boolean softDeleteIfVersion(
            @Param("id") Long id, @Param("expected") long expectedVersion, @Param("stamp") AuditStamp stamp);

    String RESTORE_SQL =
            """
            UPDATE example_note SET deleted = FALSE, updated_by = #{stamp.actor}, updated_at = #{stamp.at}, version = version + 1
            WHERE id = #{id} AND deleted = TRUE AND updated_at <= #{stamp.at}
            """;

    @Override
    @Update(RESTORE_SQL)
    boolean restore(@Param("id") Long id, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(RESTORE_SQL + " AND version = #{expected}")
    boolean restoreIfVersion(
            @Param("id") Long id, @Param("expected") long expectedVersion, @Param("stamp") AuditStamp stamp);

    @Override
    @Select(
            "SELECT created_by, created_at, updated_by, updated_at FROM example_note WHERE id = #{id} AND deleted = FALSE")
    @ConstructorArgs({
        @Arg(column = "created_by", javaType = String.class),
        @Arg(column = "created_at", javaType = Instant.class),
        @Arg(column = "updated_by", javaType = String.class),
        @Arg(column = "updated_at", javaType = Instant.class)
    })
    Optional<AuditInfo> findAuditById(@Param("id") long id);

    @Override
    @Select("SELECT id, topic FROM example_note WHERE id = #{id} AND deleted = FALSE")
    @Results(id = "note")
    @ConstructorArgs({@Arg(column = "id", javaType = long.class), @Arg(column = "topic", javaType = String.class)})
    Optional<Note> findById(@Param("id") long id);

    @Override
    @Select("SELECT id, topic FROM example_note WHERE topic = #{topic} AND deleted = FALSE ORDER BY id")
    @ResultMap("note")
    List<Note> findByTopic(@Param("topic") String topic);

    @Override
    default Slice<Note> pageByTopic(String topic, PageRequest<Long> request) {
        return request.slice(selectPage(topic, request.after().orElse(null), request.fetchLimit(), request.offset()));
    }

    @Select(
            """
            <script>
            SELECT id, topic FROM example_note WHERE topic = #{topic} AND deleted = FALSE
            <if test="after != null">AND id &gt; #{after}</if>
            ORDER BY id LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    @ResultMap("note")
    List<Note> selectPage(
            @Param("topic") String topic,
            @Param("after") @org.jspecify.annotations.Nullable Long after,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Override
    default Slice<Note> search(SearchRequest<NoteSearch, Note> request) {
        var criteria = request.criteria();
        var page = request.page();
        var params = new SearchParams(
                criteria.topic().orElse(null),
                criteria.created().from().orElse(null),
                criteria.created().until().orElse(null),
                criteria.byTopic(),
                criteria.order().descending(),
                request.afterKey().orElse(null),
                new Bounds(page.fetchLimit(), page.offset()));
        return page.slice(searchPage(params));
    }

    record Bounds(int limit, int offset) {}

    record SearchParams(
            @org.jspecify.annotations.Nullable String topic,
            @org.jspecify.annotations.Nullable Instant fromTime,
            @org.jspecify.annotations.Nullable Instant untilTime,
            boolean byTopic,
            boolean descending,
            @org.jspecify.annotations.Nullable Note cursor,
            Bounds bounds) {}

    @Select(
            """
            <script>
            SELECT id, topic FROM example_note WHERE deleted = FALSE
            <if test="topic != null">AND topic = #{topic}</if>
            <if test="fromTime != null">AND created_at &gt;= #{fromTime}</if>
            <if test="untilTime != null">AND created_at &lt; #{untilTime}</if>
            <choose>
              <when test="byTopic and descending">
                <if test="cursor != null">AND (topic &lt; #{cursor.topic} OR (topic = #{cursor.topic} AND id &lt; #{cursor.id}))</if>
                ORDER BY topic DESC, id DESC
              </when>
              <when test="byTopic">
                <if test="cursor != null">AND (topic &gt; #{cursor.topic} OR (topic = #{cursor.topic} AND id &gt; #{cursor.id}))</if>
                ORDER BY topic ASC, id ASC
              </when>
              <when test="descending">
                <if test="cursor != null">AND id &lt; #{cursor.id}</if>
                ORDER BY id DESC
              </when>
              <otherwise>
                <if test="cursor != null">AND id &gt; #{cursor.id}</if>
                ORDER BY id ASC
              </otherwise>
            </choose>
            LIMIT #{bounds.limit} OFFSET #{bounds.offset}
            </script>
            """)
    @ResultMap("note")
    List<Note> searchPage(SearchParams params);
}
