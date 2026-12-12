package br.com.bugdetective.project.infrastructure.persistence;

import br.com.bugdetective.project.domain.model.ProjectVersion;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ProjectVersionMapper {
    ProjectVersionJpaEntity toEntity(ProjectVersion model);
    ProjectVersion toDomain(ProjectVersionJpaEntity entity);
}
