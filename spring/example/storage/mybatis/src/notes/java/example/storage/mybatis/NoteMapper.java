package example.storage.mybatis;

import example.domain.Note;
import example.domain.NoteStore;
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
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

@Mapper
public interface NoteMapper extends NoteStore {
    @Override
    @Insert("INSERT INTO example_note (id, topic) VALUES (#{note.id}, #{note.topic})")
    void save(@Param("note") Note note);

    @Override
    @Select("SELECT id, topic FROM example_note WHERE id = #{id}")
    @Results(id = "note")
    @ConstructorArgs({@Arg(column = "id", javaType = long.class), @Arg(column = "topic", javaType = String.class)})
    Optional<Note> findById(@Param("id") long id);

    @Override
    @Select("SELECT id, topic FROM example_note WHERE topic = #{topic} ORDER BY id")
    @ResultMap("note")
    List<Note> findByTopic(@Param("topic") String topic);

    @Override
    default Slice<Note> pageByTopic(String topic, PageRequest<Long> request) {
        return request.slice(selectPage(topic, request.after().orElse(null), request.fetchLimit(), request.offset()));
    }

    @Select(
            """
            <script>
            SELECT id, topic FROM example_note WHERE topic = #{topic}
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
