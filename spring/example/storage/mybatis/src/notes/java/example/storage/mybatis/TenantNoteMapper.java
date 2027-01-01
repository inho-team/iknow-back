package example.storage.mybatis;

import example.domain.Note;
import example.domain.TenantNoteStore;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface TenantNoteMapper extends TenantNoteStore {
    String ACTIVE =
            "SELECT id, topic, version FROM example_tenant_note WHERE tenant_id=#{query.tenant} AND deleted=FALSE";

    @Override
    @Insert(
            """
        INSERT INTO example_tenant_note (tenant_id,id,topic,created_by,updated_by)
        VALUES (#{writer.tenant},#{note.id},#{note.topic},#{writer.actor},#{writer.actor})
        """)
    void insert(@Param("writer") Writer writer, @Param("note") Note note);

    @Override
    @Select(ACTIVE + " AND id=#{id}")
    Optional<Row> find(@Param("query") Query query, @Param("id") long id);

    @Override
    @Select(ACTIVE + " AND id>#{after} ORDER BY id LIMIT #{limit}")
    List<Row> list(@Param("query") Query query, @Param("after") long afterId, @Param("limit") int limit);

    @Override
    @Update(
            """
        UPDATE example_tenant_note SET topic=CASE WHEN #{change}='EDIT' THEN #{note.topic} ELSE topic END,
          deleted=(#{change}='DELETE'),version=version+1,updated_by=#{writer.actor},updated_at=CURRENT_TIMESTAMP
        WHERE tenant_id=#{writer.tenant} AND id=#{note.id} AND version=#{version} AND deleted=(#{change}='RESTORE')
        """)
    int change(
            @Param("writer") Writer writer,
            @Param("note") Note note,
            @Param("version") long version,
            @Param("change") Change change);
}
