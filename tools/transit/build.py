"""Turns the Bengaluru GTFS feeds into the small files the backend ships with.

    python build.py bmrcl.zip bmtc.zip ../../src/main/resources/transit

Feeds: github.com/Vonter/bmrcl-gtfs and github.com/Vonter/bmtc-gtfs (ODbL).
"""
import collections
import csv
import datetime
import gzip
import io
import json
import os
import sys
import zipfile


def rows(feed, name):
    if name + '.txt' not in feed.namelist():
        return
    with feed.open(name + '.txt') as raw:
        yield from csv.DictReader(io.TextIOWrapper(raw, 'utf-8-sig'))


def seconds(clock):
    h, m, s = map(int, clock.split(':'))
    return h * 3600 + m * 60 + s


def services_by_day(feed):
    """The services that run on an ordinary weekday, a Saturday and a Sunday."""
    calendar = list(rows(feed, 'calendar'))
    days = {}
    for label, column, weekday in (('weekday', 'wednesday', 2), ('saturday', 'saturday', 5), ('sunday', 'sunday', 6)):
        running = {c['service_id'] for c in calendar if c[column] == '1'}
        if not running:
            # Some feeds name these days only date by date: take the service added most often.
            added = collections.Counter(
                d['service_id'] for d in rows(feed, 'calendar_dates')
                if d['exception_type'] == '1'
                and datetime.datetime.strptime(d['date'], '%Y%m%d').weekday() == weekday)
            running = {service for service, _ in added.most_common(1)}
        days[label] = running
    return days


def build(feed):
    stations = {s['stop_id']: s for s in rows(feed, 'stops')}
    station_of = {i: s.get('parent_station') or i for i, s in stations.items()}
    names = {r['route_id']: r['route_short_name'] for r in rows(feed, 'routes')}
    trips = {t['trip_id']: t for t in rows(feed, 'trips')}

    calls = collections.defaultdict(list)
    for t in rows(feed, 'stop_times'):
        calls[t['trip_id']].append(
            (int(t['stop_sequence']), station_of[t['stop_id']], seconds(t['departure_time'])))

    # route and direction -> stop pattern -> [(service, times)]
    patterns = collections.defaultdict(lambda: collections.defaultdict(list))
    for trip_id, made in calls.items():
        made.sort()
        trip = trips[trip_id]
        pattern = tuple(stop for _, stop, _ in made)
        patterns[(trip['route_id'], trip.get('direction_id', ''))][pattern].append(
            (trip['service_id'], [time for _, _, time in made]))

    days = services_by_day(feed)
    lines, used = [], set()
    for (route, _), found in sorted(patterns.items()):
        # The usual path of this route in this direction; short and odd runs are left out.
        stop_ids, runs = max(found.items(), key=lambda item: len(item[1]))
        if len(stop_ids) < 2:
            continue
        times = sorted((run for _, run in runs), key=lambda run: run[-1] - run[0])[len(runs) // 2]
        headway = {}
        for label, services in days.items():
            starts = collections.Counter(run[0] // 3600 % 24 for service, run in runs if service in services)
            headway[label] = [round(60 / starts[h]) or 1 if starts[h] else None for h in range(24)]
        lines.append({'name': names[route], 'stopIds': list(stop_ids),
                      'minutes': [round((t - times[0]) / 60) for t in times], 'headway': headway})
        used.update(stop_ids)

    stops = [{'id': i, 'name': stations[i]['stop_name'], 'lat': float(stations[i]['stop_lat']),
              'lng': float(stations[i]['stop_lon'])} for i in sorted(used)]
    return {'stops': stops, 'lines': lines}


def main(metro_zip, bus_zip, out):
    for source, target in ((metro_zip, 'metro.json.gz'), (bus_zip, 'bus.json.gz')):
        with zipfile.ZipFile(source) as feed:
            data = build(feed)
        text = json.dumps(data, ensure_ascii=False, separators=(',', ':')).encode('utf-8')
        path = os.path.join(out, target)
        with open(path, 'wb') as file:
            # No timestamp, so the same feed gives the same file.
            file.write(gzip.compress(text, mtime=0))
        print(target, len(data['stops']), 'stops', len(data['lines']), 'lines', os.path.getsize(path), 'bytes')


if __name__ == '__main__':
    main(*sys.argv[1:])
