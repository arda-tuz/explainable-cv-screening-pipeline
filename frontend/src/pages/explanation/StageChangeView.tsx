import { Anchor, Badge, Group, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import type { StageChange, TokenType } from '@/api/generated/client/model';
import { InfoList } from '@/components/InfoList';

/** Details of a stage change below the server sentence, never repeating it (16.12.6 table; exhaustive switch). */
export function StageChangeView({ change }: { change: StageChange }) {
  const { t } = useTranslation();
  switch (change.kind) {
    case 'PARSING':
      return (
        <InfoList
          items={[
            {
              label: t('snapshot.sections'),
              value:
                change.presentSections.length === 0
                  ? t('snapshot.none')
                  : change.presentSections.map((s) => t(`sectionType.${s}`)).join(', '),
            },
            {
              label: t('snapshot.pages'),
              value: change.pageCount === null ? '-' : String(change.pageCount),
            },
          ]}
        />
      );
    case 'ANONYMIZATION':
      return (
        <Group gap={6} wrap="wrap">
          {Object.entries(change.replacementCounts).map(([type, count]) => (
            <Badge key={type} className="ecsp-status-badge" data-family="neutral" size="sm">
              {`${t(`tokenType.${type as TokenType}`)} ${count}`}
            </Badge>
          ))}
        </Group>
      );
    case 'SKILL_EXTRACTION':
      return (
        <Group gap={6} wrap="wrap">
          {change.skillNames.map((name) => (
            <Badge key={name} className="ecsp-status-badge" data-family="neutral" size="sm">
              {name}
            </Badge>
          ))}
        </Group>
      );
    case 'MATCHING':
      return change.missingIds.length === 0 ? null : (
        <Group gap={6} wrap="wrap">
          <Text size="sm">{t('timeline.missing')}</Text>
          {change.missingIds.map((id) => (
            <Anchor
              key={id}
              component={Link}
              to={`?tab=evidence#req-${id}`}
              size="sm"
              fw={600}
              underline="always"
            >
              {id}
            </Anchor>
          ))}
        </Group>
      );
    case 'SCORING':
      return (
        <Anchor component={Link} to="?tab=score" size="sm" underline="always">
          {t('timeline.seeBreakdown')}
        </Anchor>
      );
    case 'JUSTIFICATION':
      return (
        <Anchor component={Link} to="?tab=score" size="sm" underline="always">
          {t('timeline.readJustification')}
        </Anchor>
      );
  }
}
