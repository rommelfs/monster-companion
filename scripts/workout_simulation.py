#!/usr/bin/env python3
"""Offline timing audit of a Companion import preview; never writes a calendar or starts training."""
import argparse
import json
from pathlib import Path
from family_planner import FamilyError,encoded,private_file


def simulate(preview):
    budget=preview.get('duration_minutes')
    if type(budget) is not int or budget<=0:raise FamilyError('invalid_simulation_budget')
    exercises=preview.get('exercises')
    if not isinstance(exercises,list) or not exercises:raise FamilyError('missing_simulation_exercises')
    rows=[];work=0;rest=0;unknown=False
    for position,exercise in enumerate(exercises,1):
        sets=exercise.get('sets')
        if not isinstance(sets,list) or not sets:raise FamilyError('missing_simulation_sets')
        seconds=0;pauses=0;timed=True
        for index,item in enumerate(sets):
            duration=item.get('duration_seconds');reps=item.get('repetitions');pause=item.get('rest_seconds')
            if (duration is None)==(reps is None):raise FamilyError('ambiguous_simulation_dosage')
            if duration is not None:
                if type(duration) is not int or duration<=0:raise FamilyError('invalid_simulation_duration')
                seconds+=duration
            else:
                if type(reps) is not int or reps<=0:raise FamilyError('invalid_simulation_repetitions')
                timed=False
            if type(pause) is not int or pause<0:raise FamilyError('invalid_simulation_rest')
            # This audit convention is explicit, not an asserted Speediance playback contract.
            if index<len(sets)-1:pauses+=pause
        work+=seconds;rest+=pauses;unknown|=not timed
        rows.append({'position':position,'title':exercise.get('title','Übung'),'phase':exercise.get('phase'),
                     'sets':sets,'specified_work_seconds':seconds if timed else None,'between_set_rest_seconds':pauses})
    total=None if unknown else work+rest
    return {'schema_version':1,'kind':'offline_timing_simulation','budget_seconds':budget*60,
            'rest_convention':'between_sets_within_same_exercise_only',
            'specified_work_seconds':None if unknown else work,'between_set_rest_seconds':rest,
            'specified_total_seconds':total,'unallocated_budget_seconds':None if unknown else budget*60-total,
            'within_budget':None if unknown else total<=budget*60,'exercises':rows,
            'transition_duration_verified':False,'repetition_tempo_assumed':False,
            'actual_duration_verified':False,'ready_to_start':False,'calendar_written':False,
            'context_live_refreshed':False}


def report(value):
    def duration(seconds):return 'unbekannt' if seconds is None else ('−' if seconds<0 else '')+f'{abs(seconds)//60}:{abs(seconds)%60:02d} min'
    phases={'warm_up':'Aufwärmen','main':'Hauptteil','cool_down':'Cool-down'}
    lines=['# 60-Minuten-Probelauf' if value['budget_seconds']==3600 else '# Trainings-Probelauf','',
           '**Lokale Simulation, noch kein Speediance-Kalendereintrag und nicht startbereit.**','',
           'Die Satzvorgaben stammen unverändert aus der lokalen Importvorschau. Ein Live-Abgleich der Profilhinweise und des Geräts steht aus.','',
           '| Phase | Übung | Vorgaben |','| --- | --- | --- |']
    for row in value['exercises']:
        dosages=[str(s['duration_seconds'])+' s' if s.get('duration_seconds') is not None else str(s['repetitions'])+' Wdh.' for s in row['sets']]
        dose=f"{len(dosages)} × {dosages[0]}" if len(set(dosages))==1 else ', '.join(dosages)
        pauses=sorted({s['rest_seconds'] for s in row['sets']});dose+=' · Pause '+('/'.join(map(str,pauses)))+' s'
        title=str(row['title']).replace('|','/').replace('\n',' ')
        lines.append(f"| {phases.get(row['phase'],'Phase offen')} | {title} | {dose} |")
    lines+=['',f"Übungszeit: **{duration(value['specified_work_seconds'])}**. Pausen zwischen Sätzen derselben Übung: **{duration(value['between_set_rest_seconds'])}**.",
            f"Zusammen: **{duration(value['specified_total_seconds'])}**. Rest des gewählten Zeitbudgets: **{duration(value['unallocated_budget_seconds'])}**.",
            '', 'Der Budgetrest ist Zeit für Einrichtung, Seiten- und Übungswechsel; er wurde nicht als Hersteller-Pause importiert. Pausen nach dem letzten Satz einer Übung sind hier nicht zusätzlich gezählt. Wiederholungstempo, Seitenwechsel und reale Umbauzeiten werden nicht erfunden. Die echte Trainingsdauer ist unbestätigt.',
            '', 'Gewichte und Widerstandsmodus sind offen. Allgemeiner Vorlagenimport, Kalenderzuordnung und Rücklesen sind noch nicht verifiziert. Es wurde weder ein Training gestartet noch eine absolvierte Einheit in die Historie eingetragen.']
    return '\n'.join(lines)+'\n'


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('preview',type=Path);parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args();value=simulate(json.loads(args.preview.read_text()))
    private_file(args.output,encoded(value));private_file(args.output.with_suffix('.md'),report(value))
    print(json.dumps({k:v for k,v in value.items() if k not in ('exercises',)},ensure_ascii=False))


if __name__=='__main__':main()
