import { Alert, List, Stack, Table, Text, Title } from '@mantine/core';
import { IconInfoCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { ExplanationReport } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';
import { EvidenceQuote } from '@/components/EvidenceQuote';
import { RequirementKindBadge } from '@/components/RequirementKindBadge';
import { scrollRegionProps } from '@/components/scrollRegion';
import { VerdictBadge } from '@/components/VerdictBadge';

/** Requirements with verdicts (Harvey balls), skills, experience and projects in server order (16.12.6 Tab 2). */
export function EvidenceTab({ report }: { report: ExplanationReport }) {
  const { t } = useTranslation();
  const evidence = report.evidence;
  if (evidence === null) return null;
  return (
    <Stack gap="xl">
      <Title order={2}>{t('explanation.tabs.evidence')}</Title>

      <Stack gap="sm" className="ecsp-hang">
        <Title order={3}>{t('evidence.requirements', { count: evidence.verdicts.length })}</Title>
        {report.postingEditedAfterRun && (
          <Alert
            color="gray"
            variant="light"
            role="note"
            icon={<IconInfoCircle aria-hidden="true" />}
          >
            {t('evidence.postingEdited')}
          </Alert>
        )}
        <Table.ScrollContainer
          className="ecsp-stack-wrap"
          minWidth={860}
          {...scrollRegionProps(t('evidence.requirementsCaption'))}
        >
          <Table verticalSpacing="sm" className="ecsp-stack" role="table">
            <Table.Caption className="ecsp-visually-hidden">
              {t('evidence.requirementsCaption')}
            </Table.Caption>
            <Table.Thead role="rowgroup">
              <Table.Tr role="row">
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.requirement')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.kind')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.verdict')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('evidence.columns.strength')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.reason')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.evidence')}
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody role="rowgroup">
              {evidence.verdicts.map((v) => (
                <Table.Tr role="row" key={v.requirementId} id={`req-${v.requirementId}`}>
                  <Table.Td role="cell" data-lead w="22%">
                    <Text fw={600} span>
                      {v.requirementId}
                    </Text>{' '}
                    {v.requirementText ?? (
                      <Text span c="dimmed">
                        {t('evidence.removed')}
                      </Text>
                    )}
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('evidence.columns.kind')}>
                    {v.kind !== null && <RequirementKindBadge kind={v.kind} size="sm" />}
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('evidence.columns.verdict')}>
                    <VerdictBadge verdict={v.verdict} size="sm" />
                  </Table.Td>
                  <Table.Td
                    role="cell"
                    data-label={t('evidence.columns.strength')}
                    ta="right"
                    className="ecsp-tabular"
                  >
                    {formatNumber(v.strength, 2)}
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('evidence.columns.reason')} data-wide w="18%">
                    {v.reason}
                  </Table.Td>
                  <Table.Td
                    role="cell"
                    data-label={t('evidence.columns.evidence')}
                    data-wide
                    w="36%"
                  >
                    {v.evidence === null ? '-' : <EvidenceQuote text={v.evidence} />}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      </Stack>

      <Stack gap="sm" className="ecsp-hang">
        <Title order={3}>{t('evidence.skills', { count: evidence.skills.length })}</Title>
        {evidence.droppedForMissingEvidence > 0 && (
          <Text size="sm" c="dimmed">
            {t('evidence.dropped', { count: evidence.droppedForMissingEvidence })}
          </Text>
        )}
        {evidence.skills.length === 0 ? (
          <Text>{t('evidence.noSkills')}</Text>
        ) : (
          <Table.ScrollContainer
            className="ecsp-stack-wrap"
            minWidth={640}
            {...scrollRegionProps(t('evidence.skillsCaption'))}
          >
            <Table verticalSpacing="sm" className="ecsp-stack" role="table">
              <Table.Caption className="ecsp-visually-hidden">
                {t('evidence.skillsCaption')}
              </Table.Caption>
              <Table.Thead role="rowgroup">
                <Table.Tr role="row">
                  <Table.Th role="columnheader" scope="col">
                    {t('evidence.columns.skill')}
                  </Table.Th>
                  <Table.Th role="columnheader" scope="col">
                    {t('evidence.columns.level')}
                  </Table.Th>
                  <Table.Th role="columnheader" scope="col" ta="right">
                    {t('evidence.columns.years')}
                  </Table.Th>
                  <Table.Th role="columnheader" scope="col">
                    {t('evidence.columns.evidence')}
                  </Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody role="rowgroup">
                {evidence.skills.map((s) => (
                  <Table.Tr role="row" key={s.id}>
                    <Table.Td role="cell" data-lead fw={600}>
                      {s.name}
                    </Table.Td>
                    <Table.Td role="cell" data-label={t('evidence.columns.level')}>
                      {t(`skillLevel.${s.level}`)}
                    </Table.Td>
                    <Table.Td role="cell" data-label={t('evidence.columns.years')} ta="right">
                      {s.years === null ? '-' : formatNumber(s.years, 1)}
                    </Table.Td>
                    <Table.Td role="cell" data-label={t('evidence.columns.evidence')} data-wide>
                      <EvidenceQuote text={s.evidence} />
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
        )}
      </Stack>

      <Stack gap="sm" className="ecsp-hang">
        <Title order={3}>{t('evidence.experience')}</Title>
        <Text className="ecsp-reading">
          {t('evidence.relevantYears', { years: formatNumber(evidence.relevantYears, 1) })}{' '}
          {evidence.experienceSummary}
        </Text>
        <Table.ScrollContainer
          className="ecsp-stack-wrap"
          minWidth={640}
          {...scrollRegionProps(t('evidence.experienceCaption'))}
        >
          <Table verticalSpacing="sm" className="ecsp-stack" role="table">
            <Table.Caption className="ecsp-visually-hidden">
              {t('evidence.experienceCaption')}
            </Table.Caption>
            <Table.Thead role="rowgroup">
              <Table.Tr role="row">
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.role')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('evidence.columns.duration')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('evidence.columns.evidence')}
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody role="rowgroup">
              {evidence.experience.map((e) => (
                <Table.Tr role="row" key={e.id}>
                  <Table.Td role="cell" data-lead fw={600}>
                    {e.role}
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('evidence.columns.duration')} ta="right">
                    {e.durationYears === null
                      ? '-'
                      : t('evidence.years', { years: formatNumber(e.durationYears, 1) })}
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('evidence.columns.evidence')} data-wide>
                    <EvidenceQuote text={e.evidence} />
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      </Stack>

      {evidence.relevantProjects.length > 0 && (
        <Stack gap="sm" className="ecsp-hang">
          <Title order={3}>{t('evidence.projects')}</Title>
          <List spacing="sm">
            {evidence.relevantProjects.map((p) => (
              <List.Item key={p.summary}>
                <Stack gap={4}>
                  <Text>{p.summary}</Text>
                  <EvidenceQuote text={p.evidence} />
                </Stack>
              </List.Item>
            ))}
          </List>
        </Stack>
      )}
    </Stack>
  );
}
