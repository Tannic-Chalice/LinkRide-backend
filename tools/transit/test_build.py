import io
import unittest
import zipfile

from build import build


def feed(**tables):
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w') as z:
        for name, rows in tables.items():
            z.writestr(name + '.txt', '\n'.join(rows))
    return zipfile.ZipFile(data)


TINY = feed(
    stops=['stop_id,stop_name,stop_lat,stop_lon,parent_station',
           'A1,A,12.90,77.50,A', 'B1,B,12.91,77.50,B', 'A,A,12.90,77.50,', 'B,B,12.91,77.50,'],
    routes=['route_id,route_short_name', 'R,104'],
    calendar=['service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday',
              'wk,1,1,1,1,1,0,0', 'extra,0,0,0,0,0,0,0'],
    calendar_dates=['service_id,date,exception_type', 'extra,20261212,1'],  # a Saturday
    trips=['route_id,service_id,trip_id,direction_id',
           'R,wk,t1,0', 'R,wk,t2,0', 'R,wk,late,0', 'R,wk,back,1', 'R,extra,sat,0'],
    stop_times=['trip_id,arrival_time,departure_time,stop_id,stop_sequence',
                't1,08:00:00,08:00:00,A1,1', 't1,08:07:00,08:07:00,B1,2',
                't2,08:30:00,08:30:00,A1,1', 't2,08:37:00,08:37:00,B1,2',
                'late,25:10:00,25:10:00,A1,1', 'late,25:17:00,25:17:00,B1,2',
                'back,09:00:00,09:00:00,B1,1', 'back,09:09:00,09:09:00,A1,2',
                'sat,10:00:00,10:00:00,A1,1', 'sat,10:07:00,10:07:00,B1,2'],
)


class BuildTest(unittest.TestCase):
    def setUp(self):
        self.data = build(TINY)
        self.there, self.back = self.data['lines']

    def test_platforms_become_their_station(self):
        self.assertEqual(['A', 'B'], [s['id'] for s in self.data['stops']])
        self.assertEqual(['A', 'B'], self.there['stopIds'])

    def test_minutes_add_up_and_directions_stay_apart(self):
        self.assertEqual([0, 7], self.there['minutes'])
        self.assertEqual(['B', 'A'], self.back['stopIds'])
        self.assertEqual([0, 9], self.back['minutes'])

    def test_headway_per_hour_and_past_midnight(self):
        weekday = self.there['headway']['weekday']
        self.assertEqual(30, weekday[8])
        self.assertEqual(60, weekday[1])  # 25:10 is ten past one
        self.assertIsNone(weekday[12])

    def test_a_day_listed_only_by_date_is_used(self):
        self.assertEqual(60, self.there['headway']['saturday'][10])
        self.assertIsNone(self.there['headway']['sunday'][8])


if __name__ == '__main__':
    unittest.main()
