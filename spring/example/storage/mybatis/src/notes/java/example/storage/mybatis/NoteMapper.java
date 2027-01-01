package example.storage.mybatis;

import example.domain.Note;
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
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

@Mapper
public interface NoteMapper extends NoteStore {
    @Override
    @Insert(
            """
            INSERT INTO example_note (id, topic, created_by, created_at, updated_by, updated_at)
            VALUES (#{note.id}, #{note.topic}, #{stamp.actor}, #{stamp.at}, #{stamp.actor}, #{stamp.at})
            """)
    void insert(@Param("note") Note note, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(
            """
            UPDATE example_note SET topic = #{note.topic}, updated_by = #{stamp.actor}, updated_at = #{stamp.at}
            WHERE id = #{note.id} AND deleted = FALSE AND updated_at <= #{stamp.at}
            """)
    boolean update(@Param("note") Note note, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(
            """
            UPDATE example_note SET deleted = TRUE, updated_by = #{stamp.actor}, updated_at = #{stamp.at}
            WHERE id = #{id} AND deleted = FALSE AND updated_at <= #{stamp.at}
            """)
    boolean softDelete(@Param("id") Long id, @Param("stamp") AuditStamp stamp);

    @Override
    @Update(
            """
            UPDATE example_note SET deleted = FALSE, updated_by = #{stamp.actor}, updated_at = #{stamp.at}
            WHERE id = #{id} AND deleted = TRUE AND updated_at <= #{stamp.at}
            """)
    boolean restore(@Param("id") Long id, @Param("stamp") AuditStamp stamp);

    @Override
    @Select("SELECT updated_by, updated_at FROM example_note WHERE id = #{id} AND deleted = TRUE")
    @ConstructorArgs({
        @Arg(column = "updated_by", javaType = String.class),
        @Arg(column = "updated_at", javaType = Instant.class)
    })
    Optional<AuditStamp> findDeletionById(@Param("id") Long id);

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
}
