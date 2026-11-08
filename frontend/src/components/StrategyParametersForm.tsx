import type { StrategyDescriptorParametersType } from '@/api/generated/client/model';
import { RubricParametersForm } from './RubricParametersForm';
import { type ParametersFormProps, WeightedParametersForm } from './WeightedParametersForm';

export interface StrategyParametersFormProps<V> extends ParametersFormProps<V> {
  parametersType: StrategyDescriptorParametersType;
}

/** Picks the parameter form of the descriptor's `parametersType` (exhaustive switch, no default). */
export function StrategyParametersForm<V>({
  parametersType,
  ...props
}: StrategyParametersFormProps<V>) {
  switch (parametersType) {
    case 'WEIGHTED':
      return <WeightedParametersForm {...props} />;
    case 'RUBRIC':
      return <RubricParametersForm {...props} />;
  }
}
