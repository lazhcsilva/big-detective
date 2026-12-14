package br.com.bugdetective.project.infrastructure.persistence;

import br.com.bugdetective.project.domain.model.Project;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ProjectMapper {
    default String encode(List<String> packages) {
        return packages == null ? null : String.join(",", packages);
    }

    default List<String> decode(String packages) {
        if (packages == null) return null;
        return packages.isEmpty() ? List.of() : List.of(packages.split(",", -1));
    }

    ProjectJpaEntity toEntity(Project model);
    @Mapping(target = "archive", ignore = true)
    Project toDomain(ProjectJpaEntity entity);
}
