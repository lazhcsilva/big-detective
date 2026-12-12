package br.com.bugdetective.project.infrastructure.persistence;

import br.com.bugdetective.project.domain.model.Project;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ProjectMapper {
    ProjectJpaEntity toEntity(Project model);
    @Mapping(target = "archive", ignore = true)
    Project toDomain(ProjectJpaEntity entity);
}
