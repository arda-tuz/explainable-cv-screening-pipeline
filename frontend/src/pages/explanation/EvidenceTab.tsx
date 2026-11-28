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

      <Stack gap="sm">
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
          minWidth={900}
          {...scrollRegionProps(t('evidence.requirementsCaption'))}
        >
          <Table verticalSpacing="sm">
            <Table.Caption className="ecsp-visually-hidden">
              {t('evidence.requirementsCaption')}
            </Table.Caption>
            <Table.Thead>
              <Table.Tr>
                <Table.Th scope="col">{t('evidence.columns.requirement')}</Table.Th>
                <Table.Th scope="col">{t('evidence.columns.kind')}</Table.Th>
                <Table.Th scope="col">{t('evidence.columns.verdict')}</Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('evidence.columns.strength')}
                </Table.Th>
                <Table.Th scope="col">{t('evidence.columns.reason')}</Table.Th>
                <Table.Th scope="col">{t('evidence.columns.evidence')}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {evidence.verdicts.map((v) => (
                <Table.Tr key={v.requirementId} id={`req-${v.requirementId}`}>
                  <Table.Td maw={260}>
                    <Text fw={600} span>
                      {v.requirementId}
                    </Text>{' '}
                    {v.requirementText ?? (
                      <Text span c="dimmed">
                        {t('evidence.removed')}
                      </Text>
                    )}
                  </Table.Td>
                  <Table.Td>
                    {v.kind !== null && <RequirementKindBadge kind={v.kind} size="sm" />}
                  </Table.Td>
                  <Table.Td>
                    <VerdictBadge verdict={v.verdict} size="sm" />
                  </Table.Td>
                  <Table.Td ta="right" className="ecsp-tabular">
                    {formatNumber(v.strength, 2)}
                  </Table.Td>
                  <Table.Td maw={320}>{v.reason}</Table.Td>
                  <Table.Td maw={360}>
                    {v.evidence === null ? '-' : <EvidenceQuote text={v.evidence} />}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      </Stack>

      <Stack gap="sm">
        <Title order={3}>{t('evidence.skills', { count: evidence.skills.length })}</Title>
        {evidence.droppedForMissingEvidence > 0 && (
          <Text size="sm" c="dimmed">
            {t('evidence.dropped', { count: evidence.droppedForMissingEvidence })}
          </Text>
        )}
        {evidence.skills.length === 0 ? (
          <Text>{t('evidence.noSkills')}</Text>
        ) : (
          <Table.ScrollContainer minWidth={640} {...scrollRegionProps(t('evidence.skillsCaption'))}>
            <Table verticalSpacing="sm">
              <Table.Caption className="ecsp-visually-hidden">
                {t('evidence.skillsCaption')}
              </Table.Caption>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th scope="col">{t('evidence.columns.skill')}</Table.Th>
                  <Table.Th scope="col">{t('evidence.columns.level')}</Table.Th>
                  <Table.Th scope="col" ta="right">
                    {t('evidence.columns.years')}
                  </Table.Th>
                  <Table.Th scope="col">{t('evidence.columns.evidence')}</Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {evidence.skills.map((s) => (
                  <Table.Tr key={s.id}>
                    <Table.Td fw={600}>{s.name}</Table.Td>
                    <Table.Td>{t(`skillLevel.${s.level}`)}</Table.Td>
                    <Table.Td ta="right">
                      {s.years === null ? '-' : formatNumber(s.years, 1)}
                    </Table.Td>
                    <Table.Td>
                      <EvidenceQuote text={s.evidence} />
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
        )}
      </Stack>

      <Stack gap="sm">
        <Title order={3}>{t('evidence.experience')}</Title>
        <Text className="ecsp-reading">
          {t('evidence.relevantYears', { years: formatNumber(evidence.relevantYears, 1) })}{' '}
          {evidence.experienceSummary}
        </Text>
        <Table.ScrollContainer
          minWidth={640}
          {...scrollRegionProps(t('evidence.experienceCaption'))}
        >
          <Table verticalSpacing="sm">
            <Table.Caption className="ecsp-visually-hidden">
              {t('evidence.experienceCaption')}
            </Table.Caption>
            <Table.Thead>
              <Table.Tr>
                <Table.Th scope="col">{t('evidence.columns.role')}</Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('evidence.columns.duration')}
                </Table.Th>
                <Table.Th scope="col">{t('evidence.columns.evidence')}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {evidence.experience.map((e) => (
                <Table.Tr key={e.id}>
                  <Table.Td fw={600}>{e.role}</Table.Td>
                  <Table.Td ta="right">
                    {e.durationYears === null
                      ? '-'
                      : t('evidence.years', { years: formatNumber(e.durationYears, 1) })}
                  </Table.Td>
                  <Table.Td>
                    <EvidenceQuote text={e.evidence} />
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      </Stack>

      {evidence.relevantProjects.length > 0 && (
        <Stack gap="sm">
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
