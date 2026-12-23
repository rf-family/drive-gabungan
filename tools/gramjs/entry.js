import './polyfill.js';
import {TelegramClient, Api, helpers, utils, errors} from 'telegram';
import {StringSession} from 'telegram/sessions';
import bigInt from 'big-integer';
import {Buffer} from 'buffer';
globalThis.GramJS = {TelegramClient, Api, StringSession, helpers, utils, errors, bigInt, Buffer, version: '2.26.22'};
