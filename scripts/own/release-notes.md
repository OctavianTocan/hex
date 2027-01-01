after: 29979727
- Better: Optional local typing stats use one consent and time snapshot per successful keystroke. Daily, hourly, language, active-time and committed-letter counts stay together, even across a clock or consent change, with less work on the input thread.
- Better: Local correction analytics builds the same reports in one stable aggregation pass, reusing repeated diagnostic labels only while the report is generated. Large reports use less temporary memory and open faster, keeping the same distinct linked outcomes, category breakdowns and privacy controls.
