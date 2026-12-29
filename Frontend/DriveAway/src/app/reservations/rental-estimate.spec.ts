import { rentalEstimate } from './reservation.models';
import { modelKey, photo, Car } from '../vehicules/vehicule.models';

describe('Gateway catalogue and reservation contracts', () => {
  it.each([
    [1, 145],
    [6, 870],
    [7, 964.25],
    [13, 1790.75],
    [14, 1827],
  ])('prices %i inclusive rental days', (days, expected) => {
    expect(rentalEstimate(days, 145)).toBe(expected);
  });
  it.each([
    ['Renault', 'Clio', 'clio'],
    ['Peugeot', '3008', '3008'],
    ['Volkswagen', 'Golf', 'golf'],
    ['Mercedes', 'E-Class', 'classe-e'],
    ['BMW', 'X5', 'x5'],
    ['Porsche', 'Macan', 'macan'],
    ['Range Rover', 'Sport', 'range-rover'],
  ])('matches %s %s to the reviewed photograph', (marque, modele, key) => {
    const car = { marque, modele } as Car;
    expect(modelKey(car)).toBe(key);
    expect(photo(car)).toBe('media/fleet/' + key + '.jpg');
  });
  it('does not display unrelated remote photos for an unknown model', () => {
    expect(
      photo({ marque: 'Other', modele: 'Unknown', images: ['https://example.com/car.jpg'] } as Car),
    ).toBe('');
  });
});
